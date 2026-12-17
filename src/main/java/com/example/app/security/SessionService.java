package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/** 로그인 방식과 상관없는 공통 만료 규칙 */
@Service
public class SessionService {
    private final CommonDao dao;
    private final int idleMinutes;
    private final int maxMinutes;

    public SessionService(CommonDao dao, @Value("${app.session.idle-minutes}") int idleMinutes,
                          @Value("${app.session.max-minutes}") int maxMinutes) {
        this.dao = dao; this.idleMinutes = idleMinutes; this.maxMinutes = maxMinutes;
    }

    /** 본인 확인(비밀번호, 이후 구글)에 성공했을 때만 호출: 4시간이 여기서 시작 */
    public String open(String userId, String provider) {
        String id = UUID.randomUUID().toString();
        dao.updateNoScope("auth.purgeSessions", userId);   // 끝난 지 하루 지난 기록 정리
        dao.updateNoScope("auth.insertSession",
                Map.of("id", id, "userId", userId, "provider", provider, "maxMinutes", maxMinutes));
        return id;
    }

    /** 살아 있으면 마지막 활동 시각을 갱신하고 true. 검사와 갱신을 SQL 한 번으로 처리 */
    public boolean touch(String sessionId, String userId) {
        if (sessionId == null) return false;   // 이 기능 적용 전에 발급된 토큰
        return dao.updateNoScope("auth.touchSession",
                Map.of("id", sessionId, "userId", userId, "idleMinutes", idleMinutes)) == 1;
    }

    /** 4시간 만료까지 남은 초 */
    public long remainingSeconds(String sessionId) {
        Number n = dao.selectOneNoScope("auth.remainingSeconds", sessionId);
        return n == null ? 0 : Math.max(0, n.longValue());
    }

    public void close(String sessionId) { dao.updateNoScope("auth.deleteSession", sessionId); }
}
