package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import java.security.SecureRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {
    public record Issued(String userId, String sessionId, String token) {}
    private final CommonDao dao;
    private final SecureRandom random = new SecureRandom();
    private final SessionService sessions;
    public RefreshTokenService(CommonDao dao, SessionService sessions) { this.dao = dao; this.sessions = sessions; }

    @Transactional
    public Issued issue(String userId, String provider) { return create(userId, sessions.open(userId, provider)); }

    /** 예외 대신 빈 값: 계열 폐기가 롤백되지 않게 함 */
    @Transactional
    public Optional<Issued> rotate(String token) {
        String hash = sha256(token);
        Map<String, String> row = dao.selectOneNoScope("auth.findToken", hash);
        if (row == null) return Optional.empty();
        if (dao.updateNoScope("auth.useToken", hash) != 1) {   // 재사용 또는 만료
            end(row.get("familyId"));
            return Optional.empty();
        }
        if (!sessions.touch(row.get("familyId"), row.get("userId"))) {   // 30분 미사용 또는 4시간 초과
            end(row.get("familyId"));
            return Optional.empty();
        }
        return Optional.of(create(row.get("userId"), row.get("familyId")));
    }

    @Transactional
    public void revoke(String token) {
        Map<String, String> row = dao.selectOneNoScope("auth.findToken", sha256(token));
        if (row != null) end(row.get("familyId"));
    }

    private void end(String sessionId) {
        dao.updateNoScope("auth.deleteFamily", sessionId);
        sessions.close(sessionId);   // 남아 있는 Access 토큰도 즉시 무효
    }

    private Issued create(String userId, String familyId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        dao.updateNoScope("auth.insertToken",
                Map.of("hash", sha256(token), "familyId", familyId, "userId", userId));
        return new Issued(userId, familyId, token);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
