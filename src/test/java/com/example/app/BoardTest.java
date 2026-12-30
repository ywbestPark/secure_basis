package com.example.app;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;

import com.example.app.board.*;
import com.example.app.data.CommonDao;
import com.example.app.security.JwtService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class BoardTest {
    private static final String A = "zz_board_a", B = "zz_board_b", ROLE = "ZZ_BOARD";
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired com.example.app.security.SessionService sessions;
    @Autowired CommonDao dao;
    @Autowired com.example.app.data.ApiGuardService guard;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        for (long id = 10; id <= 14; id++) guard.check(id);
        clean();
        db.update("INSERT INTO SEC_ROLE (ROLE_ID, DATA_SCOPE) VALUES (?, 'SELF')", ROLE);
        for (String u : new String[] {A, B}) {
            db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, '{noop}unused-' || SYS_GUID())", u);
            db.update("INSERT INTO SEC_USER_ROLE VALUES (?, ?)", u, ROLE);
        }
        db.update("INSERT INTO SEC_ROLE_API SELECT ?, API_ID FROM SEC_API WHERE API_ID BETWEEN 10 AND 14", ROLE);
    }

    @AfterEach
    void clean() {
        SecurityContextHolder.clearContext();
        for (String u : new String[] {A, B}) {
            db.update("DELETE FROM BOARD_POST WHERE OWNER_ID = ?", u);
            db.update("DELETE FROM SEC_AUDIT_LOG WHERE USER_ID = ?", u);
            db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", u);
            db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", u);
        }
        db.update("DELETE FROM SEC_ROLE_API WHERE ROLE_ID = ?", ROLE);
        db.update("DELETE FROM SEC_ROLE WHERE ROLE_ID = ?", ROLE);
    }

    @Test @DisplayName("B는 A의 글을 조회·수정·삭제할 수 없음")
    void ownership() throws Exception {
        String body = "{\"title\":\"a-only\",\"content\":\"password=abc123\",\"ownerId\":\"" + B + "\"}";
        var created = call(A, HttpMethod.POST, "/api/posts", body);
        assertThat(created.getStatus()).isEqualTo(201);
        String url = "/api/posts/" + created.getContentAsString().replaceAll("\\D", "");

        var mine = call(A, HttpMethod.GET, url, null);
        assertThat(mine.getStatus()).isEqualTo(200);
        assertThat(mine.getContentAsString()).contains("password=****").doesNotContain("abc123")
                .contains("\"ownerId\":\"" + A + "\"");   // 요청의 ownerId는 무시

        assertThat(call(B, HttpMethod.GET, url, null).getStatus()).isEqualTo(404);
        assertThat(call(B, HttpMethod.PUT, url, "{\"title\":\"x\",\"content\":\"x\"}").getStatus()).isEqualTo(404);
        assertThat(call(B, HttpMethod.DELETE, url, null).getStatus()).isEqualTo(404);
        assertThat(call(B, HttpMethod.GET, "/api/posts", null).getContentAsString()).doesNotContain("a-only");
        assertThat(call(A, HttpMethod.DELETE, url, null).getStatus()).isEqualTo(204);
        assertThat(call(A, HttpMethod.GET, url, null).getStatus()).isEqualTo(404);
    }

    @Test @DisplayName("카테고리 저장·조회, 없는 코드는 거절")
    void category() throws Exception {
        String body = "{\"title\":\"cate-test\",\"content\":\"x\",\"categoryCd\":\"%s\"}";
        assertThat(call(A, HttpMethod.POST, "/api/posts", body.formatted("HANDOVER")).getStatus()).isEqualTo(201);
        assertThat(call(A, HttpMethod.POST, "/api/posts", body.formatted("NOPE")).getStatus()).isEqualTo(400);
        assertThat(call(A, HttpMethod.GET, "/api/posts?category=HANDOVER", null).getContentAsString()).contains("cate-test");
        assertThat(call(A, HttpMethod.GET, "/api/posts?category=KNOW", null).getContentAsString()).doesNotContain("cate-test");
    }

    @Test @DisplayName("권한 조건 없는 SQL은 실행 거부")
    void guard() {
        SecurityContextHolder.getContext().setAuthentication(
                UsernamePasswordAuthenticationToken.authenticated(A, null, List.of()));
        assertThatThrownBy(() -> dao.selectList("auth.findRoles", new PostParam()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test @DisplayName("비밀값과 개인정보 마스킹")
    void masking() {
        String out = Masker.mask("DB_PASSWORD='p@ss' user@test.com 010-1234-5678 8.8.8.8 sql 'a/\"pw1\"@db'");
        assertThat(out).doesNotContain("p@ss", "user@test.com", "010-1234-5678", "8.8.8.8", "pw1");
    }

    private MockHttpServletResponse call(String user, HttpMethod method, String url, String json) throws Exception {
        Cookie xsrf = mvc.perform(get("/api/auth/csrf")).andReturn().getResponse().getCookie("XSRF-TOKEN");
        var req = request(method, url).cookie(new Cookie("ACCESS", TestAuth.access(sessions, jwt, user)), xsrf)
                .header("X-XSRF-TOKEN", xsrf.getValue());
        if (json != null) req.contentType("application/json").content(json);
        return mvc.perform(req).andReturn().getResponse();
    }
}
