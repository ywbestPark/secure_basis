package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.app.security.JwtService;
import jakarta.servlet.http.Cookie;
import java.util.UUID;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class AuditTest {
    private static final String USER = "zz_audit_user";
    private static final String ROLE = "ZZ_AUDIT";
    private final String path = "/api/zz_" + UUID.randomUUID(); // 실행마다 고유해서 내 기록만 조회

    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired com.example.app.security.SessionService sessions;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        clean();
        db.update("INSERT INTO SEC_ROLE (ROLE_ID) VALUES (?)", ROLE);
        db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, '{noop}unused-' || SYS_GUID())", USER);
        db.update("INSERT INTO SEC_USER_ROLE VALUES (?, ?)", USER, ROLE);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_ROLE WHERE ROLE_ID = ?", ROLE);
        db.update("DELETE FROM SEC_AUDIT_LOG WHERE URL_PATH = ? OR USER_ID = ?", path, USER);
    }

    private int logged(String where, Object... args) {
        return db.queryForObject("SELECT COUNT(*) FROM SEC_AUDIT_LOG WHERE " + where, Integer.class, args);
    }

    @Test @DisplayName("비로그인 거부가 기록되고 쿼리 문자열은 남지 않음")
    void anonymousDenied() throws Exception {
        mvc.perform(get(path + "?secret=1"));
        assertThat(logged("URL_PATH = ? AND STATUS = 401 AND USER_ID IS NULL", path)).isEqualTo(1);
    }

    @Test @DisplayName("CSRF 거부가 기록됨")
    void csrfDenied() throws Exception {
        mvc.perform(post(path));
        assertThat(logged("URL_PATH = ? AND STATUS = 403", path)).isEqualTo(1);
    }

    @Test @DisplayName("권한 없는 접근은 사용자 ID와 함께 기록됨")
    void userDenied() throws Exception {
        mvc.perform(get(path).cookie(new Cookie("ACCESS", TestAuth.access(sessions, jwt, USER))));
        assertThat(logged("URL_PATH = ? AND STATUS = 403 AND USER_ID = ?", path, USER)).isEqualTo(1);
    }
}
