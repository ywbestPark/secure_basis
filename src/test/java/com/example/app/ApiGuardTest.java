package com.example.app;

import static org.assertj.core.api.Assertions.*;
import static org.springframework.security.test.web.servlet.setup.SecurityMockMvcConfigurers.springSecurity;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.example.app.board.PostParam;
import com.example.app.data.*;
import com.example.app.apiguard.TamperDetector;
import com.example.app.security.JwtService;
import jakarta.servlet.http.Cookie;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@SpringBootTest
class ApiGuardTest {
    private static final String USER = "zz_guard_user", ROLE = "ZZ_GUARD";
    private static final long TEST_API = 900;
    @Autowired WebApplicationContext context;
    @Autowired JdbcTemplate db;
    @Autowired JwtService jwt;
    @Autowired com.example.app.security.SessionService sessions;
    @Autowired ApiGuardService guard;
    @Autowired ApiRegistry registry;
    @Autowired TamperDetector tamper;
    @Autowired CommonDao dao;
    MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc = MockMvcBuilders.webAppContextSetup(context).apply(springSecurity()).build();
        clean();
        db.update("INSERT INTO SEC_ROLE (ROLE_ID, DATA_SCOPE) VALUES (?, 'SELF')", ROLE);
        db.update("INSERT INTO SEC_USER (USER_ID, PASSWORD_HASH) VALUES (?, '{noop}unused-' || SYS_GUID())", USER);
        db.update("INSERT INTO SEC_USER_ROLE VALUES (?, ?)", USER, ROLE);
        db.update("INSERT INTO SEC_ROLE_API SELECT ?, API_ID FROM SEC_API WHERE API_ID BETWEEN 10 AND 14", ROLE);
        validateBoardApis();
        tamper.refresh();
    }

    @AfterEach
    void clean() {
        RequestContextHolder.resetRequestAttributes();
        SecurityContextHolder.clearContext();
        db.update("DELETE FROM SEC_ROLE_API WHERE ROLE_ID = ? OR API_ID = ?", ROLE, TEST_API);
        db.update("DELETE FROM SEC_API_QUERY WHERE API_ID = ?", TEST_API);
        db.update("DELETE FROM SEC_API_FIELD WHERE API_ID = ?", TEST_API);
        db.update("DELETE FROM SEC_API WHERE API_ID = ?", TEST_API);
        db.update("DELETE FROM SEC_AUDIT_LOG WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER_ROLE WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_USER WHERE USER_ID = ?", USER);
        db.update("DELETE FROM SEC_ROLE WHERE ROLE_ID = ?", ROLE);
        validateBoardApis();   // 다른 테스트와 운영에 영향이 남지 않게 원상 복구
    }

    private void validateBoardApis() {
        for (long id = 10; id <= 14; id++) guard.check(id);
    }

    private void registerTestApi(String... statements) {
        db.update("INSERT INTO SEC_API (API_ID, HTTP_METHOD, URL_PATTERN, ACCESS_TYPE) VALUES (?, 'GET', '/api/zz-guard', 'SCOPED')", TEST_API);
        db.update("INSERT INTO SEC_API_FIELD VALUES (?, 'ownerId', 'USER_ID', 'OWNER_ID')", TEST_API);
        db.update("INSERT INTO SEC_API_FIELD VALUES (?, 'deptId', 'DEPT_ID', 'DEPT_ID')", TEST_API);
        for (String s : statements) db.update("INSERT INTO SEC_API_QUERY (API_ID, STMT_ID, MODE_TYPE) VALUES (?, ?, 'READ')", TEST_API, s);
    }

    private String status(long apiId) {
        return db.queryForObject("SELECT STATUS FROM SEC_API WHERE API_ID = ?", String.class, apiId);
    }

    private int call(String url) throws Exception {
        return mvc.perform(get(url).cookie(new Cookie("ACCESS", TestAuth.access(sessions, jwt, USER)))).andReturn().getResponse().getStatus();
    }

    @Test @DisplayName("게시판 API 5개가 VALID로 판정됨")
    void boardApisAreValid() {
        for (long id = 10; id <= 14; id++) {
            var r = guard.check(id);
            assertThat(r.messages()).as("API " + id).isEmpty();
            assertThat(r.status()).isEqualTo("VALID");
        }
    }

    @Test @DisplayName("잘못된 쿼리를 모두 찾아냄")
    void badStatementsDetected() {
        registerTestApi("zzguard.good", "zzguard.noOwner", "zzguard.orBypass", "zzguard.wrongBinding", "zzguard.noMarker");
        var r = guard.check(TEST_API);
        String all = String.join("\n", r.messages());
        assertThat(r.status()).isEqualTo("INVALID");
        assertThat(all).contains("zzguard.noOwner", "zzguard.orBypass", "OR", "zzguard.wrongBinding", "zzguard.noMarker", "마커");
        assertThat(all).doesNotContain("zzguard.good");
    }

    @Test @DisplayName("올바른 쿼리만 있으면 VALID")
    void goodStatement() {
        registerTestApi("zzguard.good");
        var r = guard.check(TEST_API);
        assertThat(r.messages()).isEmpty();
        assertThat(status(TEST_API)).isEqualTo("VALID");
    }

    @Test @DisplayName("INVALID인 API는 호출이 막히고 사유가 기록됨")
    void invalidApiBlocked() throws Exception {
        db.update("UPDATE SEC_API SET STATUS = 'INVALID' WHERE API_ID = 10");
        assertThat(call("/api/posts")).isEqualTo(403);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM SEC_AUDIT_LOG WHERE USER_ID = ? AND NOTE LIKE 'API_STATUS:INVALID%'",
                Integer.class, USER)).isEqualTo(1);
    }

    @Test @DisplayName("API에 등록되지 않은 쿼리는 실행 거부")
    void unregisteredQuery() {
        SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(USER, null, List.of()));
        var request = new MockHttpServletRequest();
        request.setAttribute("api.id", 11L);   // 상세 조회 API가 처리 중인 상황
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
        assertThatThrownBy(() -> dao.selectList("post.list", new PostParam())).hasMessageContaining("등록되지 않은");
        PostParam p = new PostParam();
        p.postId = 0L;
        assertThatCode(() -> dao.selectOne("post.one", p)).doesNotThrowAnyException();
    }

    @Test @DisplayName("서버가 채우는 필드를 화면이 보내면 변조로 기록")
    void tamperRecorded() throws Exception {
        assertThat(call("/api/posts?ownerId=someone")).isEqualTo(200);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM SEC_AUDIT_LOG WHERE USER_ID = ? AND NOTE LIKE '%TAMPER:ownerid%'",
                Integer.class, USER)).isEqualTo(1);
    }

    @Test @DisplayName("점검 이후 쿼리가 바뀌면 STALE")
    void staleDetected() {
        db.update("UPDATE SEC_API_QUERY SET FINGERPRINT = 'changed' WHERE API_ID = 10 AND STMT_ID = 'post.list'");
        guard.markStale();
        assertThat(status(10)).isEqualTo("STALE");
        assertThat(status(11)).isEqualTo("VALID");
    }
}
