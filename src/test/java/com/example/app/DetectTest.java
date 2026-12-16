package com.example.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.example.app.apiguard.DetectService;
import com.example.app.data.CommonDao;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class DetectTest {
    private static final String IP = "203.0.113.9";   // 문서용으로 예약된 IP: 실제 접속자와 겹치지 않음
    @Autowired DetectService detect;
    @Autowired CommonDao dao;
    @Autowired JdbcTemplate db;

    @BeforeEach
    @AfterEach
    void clean() {
        db.update("DELETE FROM SEC_DETECT_EVENT WHERE CLIENT_IP = ?", IP);
        db.update("DELETE FROM SEC_AUDIT_LOG WHERE CLIENT_IP = ?", IP);
    }

    @Test @DisplayName("로그인 실패가 기준에 닿으면 한 줄만 기록")
    void loginFailDetected() {
        var rule = db.queryForMap("SELECT THRESHOLD, USE_YN FROM SEC_DETECT_RULE WHERE RULE_ID = 'LOGIN_FAIL'");
        assumeTrue("Y".equals(rule.get("USE_YN")));
        for (int i = 0; i < ((Number) rule.get("THRESHOLD")).intValue(); i++) {
            var row = new HashMap<String, Object>(Map.of("ip", IP, "method", "POST", "path", "/api/auth/login",
                    "status", 401, "elapsed", 1));
            row.put("userId", null);
            row.put("note", null);
            dao.updateNoScope("audit.insert", row);   // 실제 기록 방식 그대로: 시간대도 함께 검증
        }
        detect.scan();
        detect.scan();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM SEC_DETECT_EVENT WHERE CLIENT_IP = ? AND RULE_ID = 'LOGIN_FAIL'",
                Integer.class, IP)).isEqualTo(1);
    }
}
