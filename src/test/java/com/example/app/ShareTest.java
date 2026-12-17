package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.example.app.security.JwtService;
import com.example.app.security.SessionService;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

@SpringBootTest
class ShareTest {
    private static final String USER = "zz_share";
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired SessionService sessions;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        clean();
        db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, '{noop}unused-' || SYS_GUID())", USER);
        db.update("INSERT INTO SEC_USER_ROLE VALUES (?, 'MEMBER')", USER);
    }

    @AfterEach
    void clean() {
        db.update("DELETE FROM BOARD_POST WHERE OWNER_ID = 'zz_writer'");
        db.update("DELETE FROM SEC_AUDIT_LOG WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", USER);
    }

    @Test @DisplayName("회원은 공개 글만 읽고 관리 API는 못 씀")
    void memberAccess() throws Exception {
        long open = post("Y"), closed = post("N");
        Cookie access = new Cookie("ACCESS", TestAuth.access(sessions, jwt, USER));
        assertThat(status("/api/shared/posts/" + open, access)).isEqualTo(200);
        assertThat(status("/api/shared/posts/" + closed, access)).isEqualTo(404);
        assertThat(status("/api/admin/posts/" + open + "/public", access)).isEqualTo(403);
        assertThat(status("/api/admin/apis", access)).isEqualTo(403);
    }

    private long post(String publicYn) {
        db.update("INSERT INTO BOARD_POST (OWNER_ID, TITLE, CONTENT, PUBLIC_YN) VALUES ('zz_writer', 't', 'c', ?)", publicYn);
        return db.queryForObject("SELECT MAX(POST_ID) FROM BOARD_POST WHERE OWNER_ID = 'zz_writer'", Long.class);
    }
    private int status(String url, Cookie access) throws Exception {
        return mvc.perform(get(url).cookie(access)).andReturn().getResponse().getStatus();
    }
}
