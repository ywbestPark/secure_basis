package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 구글 첫 로그인 자동 가입: 항상 MEMBER 역할만 부여 */
@Service
public class MemberService {
    private final CommonDao dao;
    private final PasswordEncoder encoder;
    private final boolean signup;
    private final int maxMembers;

    public MemberService(CommonDao dao, PasswordEncoder encoder, @Value("${app.google.signup}") boolean signup,
                         @Value("${app.google.max-members}") int maxMembers) {
        this.dao = dao; this.encoder = encoder; this.signup = signup; this.maxMembers = maxMembers;
    }

    /** 가입할 수 없으면 null. 중간에 실패하면 전부 되돌림 */
    @Transactional
    public String join(String provider, String uid, String email) {
        Number count = dao.selectOneNoScope("auth.countMembers", null);
        if (!signup || count.intValue() >= maxMembers) return null;
        String userId = "g_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        var p = Map.of("userId", userId, "provider", provider, "uid", uid, "email", email,
                // 아무도 모르는 무작위 비밀번호: 비밀번호 로그인은 불가
                "password", encoder.encode(UUID.randomUUID().toString()));
        dao.updateNoScope("auth.insertUser", p);
        dao.updateNoScope("auth.insertMemberRole", p);
        dao.updateNoScope("auth.insertIdentity", p);   // 같은 메일이 이미 있으면 실패 → 롤백
        return userId;
    }
}
