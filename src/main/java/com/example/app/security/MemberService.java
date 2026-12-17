package com.example.app.security;

import module java.base;
import java.security.SecureRandom;
import com.example.app.data.CommonDao;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 가입(승인 대기)과 관리자의 승인·역할·정지 */
@Service
public class MemberService {
    /** 화면에 그대로 보여 줄 거절 사유 */
    public static class Rejected extends RuntimeException { Rejected(String m) { super(m); } }
    private static final Set<String> ROLES = Set.of("MEMBER", "ADMIN");
    private final CommonDao dao;
    private final PasswordEncoder encoder;
    private final boolean signup;
    private final int maxPending;

    public MemberService(CommonDao dao, PasswordEncoder encoder, @Value("${app.member.signup}") boolean signup,
                         @Value("${app.member.max-pending}") int maxPending) {
        this.dao = dao; this.encoder = encoder; this.signup = signup; this.maxPending = maxPending;
    }

    private boolean open() {
        Number pending = dao.selectOneNoScope("auth.countPending", null);
        return signup && pending.intValue() < maxPending;   // 가입 도배 방지
    }

    /** 아이디·비밀번호 가입: 역할 없이 PENDING으로 저장 */
    @Transactional
    public void register(String userId, String password) {
        if (userId == null || !userId.matches("[a-z0-9]{4,20}")) throw new Rejected("아이디는 영문 소문자와 숫자 4~20자입니다.");
        check(password);
        if (!open()) throw new Rejected("지금은 가입을 받을 수 없습니다.");
        if (dao.selectOneNoScope("auth.findUser", userId) != null) throw new Rejected("사용할 수 없는 아이디입니다.");
        dao.updateNoScope("auth.insertUser", Map.of("userId", userId, "password", encoder.encode(password)));
    }

    /** 구글 첫 로그인: 승인 대기로 저장. 가입할 수 없으면 null */
    @Transactional
    public String join(String provider, String uid, String email) {
        if (!open()) return null;
        String userId = "g_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        var p = Map.of("userId", userId, "provider", provider, "uid", uid, "email", email,
                // 아무도 모르는 무작위 비밀번호: 비밀번호 로그인은 불가
                "password", encoder.encode(UUID.randomUUID().toString()));
        dao.updateNoScope("auth.insertUser", p);
        dao.updateNoScope("auth.insertIdentity", p);   // 같은 메일이 이미 있으면 실패 → 롤백
        return userId;
    }

    public boolean pending(String userId) {
        Map<String, Object> u = dao.selectOneNoScope("auth.findUser", userId);
        return u != null && "PENDING".equals(u.get("status"));
    }

    public List<Map<String, Object>> list() { return dao.selectListNoScope("auth.members", null); }

    /** 승인, 역할 변경, 정지 */
    @Transactional
    public void change(String admin, String target, String status, String role) {
        other(admin, target);
        if ("STOP".equals(status)) {
            dao.updateNoScope("auth.setStatus", Map.of("userId", target, "status", "STOP"));
        } else if ("ACTIVE".equals(status) && role != null && ROLES.contains(role)) {
            dao.updateNoScope("auth.setStatus", Map.of("userId", target, "status", "ACTIVE"));
            dao.updateNoScope("auth.deleteRoles", target);
            dao.updateNoScope("auth.insertRole", Map.of("userId", target, "role", role));
        } else {
            throw new Rejected("상태 또는 역할이 올바르지 않습니다.");
        }
        revoke(target);   // 바뀐 권한으로 다시 로그인하게 함
    }

    /** 가입 거절: 승인 대기만 삭제 가능 */
    @Transactional
    public void reject(String admin, String target) {
        other(admin, target);
        if (!pending(target)) throw new Rejected("승인 대기 상태가 아닙니다.");
        revoke(target);
        dao.updateNoScope("auth.deleteUser", target);
    }

    /** 비밀번호 분실: 임시 비밀번호는 이 응답에서 한 번만 보여 줌 */
    @Transactional
    public String resetPassword(String admin, String target) {
        other(admin, target);
        byte[] b = new byte[12];
        new SecureRandom().nextBytes(b);
        String temp = Base64.getUrlEncoder().withoutPadding().encodeToString(b);
        dao.updateNoScope("auth.setPassword", Map.of("userId", target, "password", encoder.encode(temp)));
        revoke(target);
        return temp;
    }

    /** 본인 비밀번호 변경. 틀리면 로그인 실패와 같은 잠금 횟수에 포함 */
    public void changePassword(String userId, String current, String next) {
        check(next);
        Map<String, Object> u = dao.selectOneNoScope("auth.findUser", userId);
        if (((Number) u.get("locked")).intValue() == 1 || current == null
                || !encoder.matches(current, (String) u.get("password"))) {
            dao.updateNoScope("auth.loginFailed", userId);
            throw new Rejected("현재 비밀번호를 확인해 주세요.");
        }
        dao.updateNoScope("auth.setPassword", Map.of("userId", userId, "password", encoder.encode(next)));
        revoke(userId);
    }

    private void check(String password) {   // bcrypt는 72바이트까지만 처리
        if (password == null || password.length() < 10 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new Rejected("비밀번호는 10자 이상, 72바이트 이하입니다.");
        }
    }
    private void other(String admin, String target) {   // 관리자가 한 명도 없게 되는 사고 방지
        if (admin.equals(target)) throw new Rejected("본인 계정은 바꿀 수 없습니다.");
        if (dao.selectOneNoScope("auth.findUser", target) == null) throw new Rejected("없는 계정입니다.");
    }
    private void revoke(String userId) {
        dao.updateNoScope("auth.deleteUserTokens", userId);
        dao.updateNoScope("auth.deleteUserSessions", userId);
    }
}
