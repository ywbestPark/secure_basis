package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import java.security.SecureRandom;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RefreshTokenService {
    public record Issued(String userId, String token) {}
    private final CommonDao dao;
    private final SecureRandom random = new SecureRandom();
    public RefreshTokenService(CommonDao dao) { this.dao = dao; }

    @Transactional
    public Issued issue(String userId) { return create(userId, UUID.randomUUID().toString()); }

    /** 예외 대신 빈 값: 계열 폐기가 롤백되지 않게 함 */
    @Transactional
    public Optional<Issued> rotate(String token) {
        String hash = sha256(token);
        Map<String, String> row = dao.selectOneNoScope("auth.findToken", hash);
        if (row == null) return Optional.empty();
        if (dao.updateNoScope("auth.useToken", hash) != 1) {   // 재사용 또는 만료
            dao.updateNoScope("auth.deleteFamily", row.get("familyId"));
            return Optional.empty();
        }
        return Optional.of(create(row.get("userId"), row.get("familyId")));
    }

    @Transactional
    public void revoke(String token) {
        Map<String, String> row = dao.selectOneNoScope("auth.findToken", sha256(token));
        if (row != null) dao.updateNoScope("auth.deleteFamily", row.get("familyId"));
    }

    private Issued create(String userId, String familyId) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        dao.updateNoScope("auth.insertToken",
                Map.of("hash", sha256(token), "familyId", familyId, "userId", userId));
        return new Issued(userId, token);
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
