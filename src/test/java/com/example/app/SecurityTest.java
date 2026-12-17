package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.servlet.http.Cookie;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** 실제 DB를 사용한다. 전용 계정(zz_it_user)을 만들고 끝나면 지운다. */
@SpringBootTest
class SecurityTest {
    private static final String USER = "zz_it_user";
    private static final String ROLE = "ZZ_IT";
    private static final String PASSWORD = UUID.randomUUID().toString(); // 매번 무작위: 코드에 비밀번호 없음

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired PasswordEncoder encoder;
    @Value("${app.jwt.secret}") String secret;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build(); // 보안 필터 포함
        clean();
        db.update("INSERT INTO SEC_ROLE (ROLE_ID) VALUES (?)", ROLE);
        db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, ?)", USER, encoder.encode(PASSWORD));
        db.update("INSERT INTO SEC_USER_ROLE VALUES (?, ?)", USER, ROLE);
        int granted = db.update("INSERT INTO SEC_ROLE_API SELECT ?, API_ID FROM SEC_API "
                + "WHERE HTTP_METHOD = 'GET' AND URL_PATTERN = '/api/me'", ROLE);
        assertThat(granted).as("/api/me 가 SEC_API에 등록되어 있어야 함").isEqualTo(1);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM SEC_REFRESH_TOKEN WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_ROLE_API WHERE ROLE_ID = ?", ROLE);
        db.update("DELETE FROM SEC_ROLE WHERE ROLE_ID = ?", ROLE);
    }

    @Test @DisplayName("비로그인 요청은 401")
    void anonymous() throws Exception {
        assertThat(mvc.perform(get("/api/me")).andReturn().getResponse().getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("위조·타 키 서명·만료 토큰은 401")
    void badTokens() throws Exception {
        String otherKey = Jwts.builder().issuer("secure-app").subject(USER)
                .signWith(Keys.hmacShaKeyFor(new byte[32])).compact();
        String expired = Jwts.builder().issuer("secure-app").subject(USER)
                .expiration(Date.from(Instant.now().minusSeconds(60)))
                .signWith(Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret))).compact();
        for (String token : new String[] {"a.b.c", otherKey, expired}) {
            assertThat(me(new Cookie("ACCESS", token))).isEqualTo(401);
        }
    }

    @Test @DisplayName("로그인 성공: 204, 쿠키는 HttpOnly + Secure")
    void loginSuccess() throws Exception {
        var res = login(PASSWORD);
        assertThat(res.getStatus()).isEqualTo(204);
        for (String name : new String[] {"ACCESS", "REFRESH"}) {
            Cookie c = res.getCookie(name);
            assertThat(c).isNotNull();
            assertThat(c.isHttpOnly()).isTrue();
            assertThat(c.getSecure()).isTrue();
        }
        assertThat(me(res.getCookie("ACCESS"))).isEqualTo(200);
    }

    @Test @DisplayName("CSRF 토큰 없는 로그인은 403")
    void csrfRequired() throws Exception {
        var res = mvc.perform(post("/api/auth/login").contentType("application/json")
                .content(body(PASSWORD))).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(403);
        assertThat(res.getCookie("ACCESS")).isNull();
    }

    @Test @DisplayName("미등록 API는 로그인해도 403")
    void unregisteredApi() throws Exception {
        Cookie access = login(PASSWORD).getCookie("ACCESS");
        var res = mvc.perform(get("/api/nothing").cookie(access)).andReturn().getResponse();
        assertThat(res.getStatus()).isEqualTo(403);
    }

    @Test @DisplayName("5회 실패하면 올바른 비밀번호도 거부")
    void lockAfterFiveFailures() throws Exception {
        for (int i = 0; i < 5; i++) assertThat(login("wrong").getStatus()).isEqualTo(401);
        assertThat(login(PASSWORD).getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("사용자를 정지하면 발급된 토큰도 즉시 무효")
    void disabledUser() throws Exception {
        Cookie access = login(PASSWORD).getCookie("ACCESS");
        db.update("UPDATE SEC_USER SET STATUS = 'STOP' WHERE USER_ID = ?", USER);
        assertThat(me(access)).isEqualTo(401);
    }

    @Test @DisplayName("Refresh 재사용을 감지하면 계열 전체 폐기")
    void refreshReuse() throws Exception {
        Cookie old = login(PASSWORD).getCookie("REFRESH");
        var first = send("/api/auth/refresh", null, old);
        assertThat(first.getStatus()).isEqualTo(204);
        Cookie rotated = first.getCookie("REFRESH");
        assertThat(rotated.getValue()).isNotEqualTo(old.getValue());
        assertThat(send("/api/auth/refresh", null, old).getStatus()).isEqualTo(401);
        assertThat(send("/api/auth/refresh", null, rotated).getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("로그아웃한 Refresh 토큰은 사용 불가")
    void logout() throws Exception {
        Cookie refresh = login(PASSWORD).getCookie("REFRESH");
        assertThat(send("/api/auth/logout", null, refresh).getStatus()).isEqualTo(204);
        assertThat(send("/api/auth/refresh", null, refresh).getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("29분 미사용은 유지, 31분 미사용은 Access와 Refresh 모두 거부")
    void idleTimeout() throws Exception {
        var res = login(PASSWORD);
        idle(29);
        assertThat(me(res.getCookie("ACCESS"))).isEqualTo(200);
        idle(31);
        assertThat(me(res.getCookie("ACCESS"))).isEqualTo(401);
        assertThat(send("/api/auth/refresh", null, res.getCookie("REFRESH")).getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("4시간이 지나면 방금 사용했어도 거부")
    void absoluteTimeout() throws Exception {
        var res = login(PASSWORD);
        db.update("UPDATE SEC_SESSION SET EXPIRES_AT = SYS_EXTRACT_UTC(SYSTIMESTAMP) - INTERVAL '1' MINUTE WHERE USER_ID = ?", USER);
        assertThat(me(res.getCookie("ACCESS"))).isEqualTo(401);
        assertThat(send("/api/auth/refresh", null, res.getCookie("REFRESH")).getStatus()).isEqualTo(401);
    }

    @Test @DisplayName("로그아웃하면 남은 Access 토큰도 즉시 무효")
    void logoutKillsAccess() throws Exception {
        var res = login(PASSWORD);
        send("/api/auth/logout", null, res.getCookie("REFRESH"));
        assertThat(me(res.getCookie("ACCESS"))).isEqualTo(401);
    }

    private void idle(int minutes) {
        db.update("UPDATE SEC_SESSION SET LAST_AT = SYS_EXTRACT_UTC(SYSTIMESTAMP) - NUMTODSINTERVAL(?, 'MINUTE') WHERE USER_ID = ?",
                minutes, USER);
    }

    private String body(String password) {
        return "{\"userId\":\"" + USER + "\",\"password\":\"" + password + "\"}";
    }

    private MockHttpServletResponse login(String password) throws Exception {
        return send("/api/auth/login", body(password));
    }

    private int me(Cookie access) throws Exception {
        return mvc.perform(get("/api/me").cookie(access)).andReturn().getResponse().getStatus();
    }

    /** 실제 화면처럼 CSRF 쿠키를 받아 헤더에 실어 POST */
    private MockHttpServletResponse send(String url, String json, Cookie... cookies) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();
        var req = post(url).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
        if (cookies.length > 0) req.cookie(cookies);
        if (json != null) req.contentType("application/json").content(json);
        return mvc.perform(req).andReturn().getResponse();
    }
}
