package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.example.app.security.JwtService;
import com.example.app.security.SessionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class MemberTest {
    private static final String NEW = "zzsignup", BOSS = "zzboss", PW = "test-password-1";
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired SessionService sessions;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        clean();
        db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, '{noop}unused-' || SYS_GUID())", BOSS);
        db.update("INSERT INTO SEC_USER_ROLE VALUES (?, 'ADMIN')", BOSS);
    }

    @AfterEach
    void clean() {
        for (String id : new String[] {NEW, BOSS}) {
            db.update("DELETE FROM SEC_AUDIT_LOG WHERE USER_ID = ?", id);
            db.update("DELETE FROM SEC_REFRESH_TOKEN WHERE USER_ID = ?", id);
            db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", id);
            db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", id);
        }
    }

    @Test @DisplayName("가입 직후에는 로그인 불가, 승인하면 가능. 회원은 관리 API 불가")
    void approval() throws Exception {
        assertThat(send(HttpMethod.POST, "/api/auth/signup", credentials(NEW))).isEqualTo(204);
        assertThat(send(HttpMethod.POST, "/api/auth/login", credentials(NEW))).isEqualTo(401);
        Cookie boss = new Cookie("ACCESS", TestAuth.access(sessions, jwt, BOSS));
        assertThat(send(HttpMethod.PUT, "/api/admin/members/" + NEW,
                "{\"status\":\"ACTIVE\",\"role\":\"MEMBER\"}", boss)).isEqualTo(204);
        assertThat(send(HttpMethod.POST, "/api/auth/login", credentials(NEW))).isEqualTo(204);
        Cookie member = new Cookie("ACCESS", TestAuth.access(sessions, jwt, NEW));
        assertThat(mvc.perform(get("/api/admin/members").cookie(member)).andReturn().getResponse().getStatus())
                .isEqualTo(403);
    }

    private String credentials(String userId) {
        return "{\"userId\":\"" + userId + "\",\"password\":\"" + PW + "\"}";
    }

    /** 실제 화면처럼 CSRF 쿠키를 받아 헤더에 실어 보냄. csrf() 도구는 다른 테스트에 영향을 줘서 쓰지 않음 */
    private int send(HttpMethod method, String url, String json, Cookie... cookies) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        assertThat(xsrf).isNotNull();
        var req = request(method, url).cookie(xsrf).header("X-XSRF-TOKEN", xsrf.getValue());
        if (cookies.length > 0) req.cookie(cookies);
        req.contentType(MediaType.APPLICATION_JSON).content(json);
        return mvc.perform(req).andReturn().getResponse().getStatus();
    }
}
