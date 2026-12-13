package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.*;
import org.springframework.stereotype.Service;

@Service
public class AccountService implements UserDetailsService {
    private final CommonDao dao;
    public AccountService(CommonDao dao) { this.dao = dao; }

    @Override
    public UserDetails loadUserByUsername(String userId) {
        Map<String, Object> u = dao.selectOneNoScope("auth.findUser", userId);
        if (u == null) throw new UsernameNotFoundException("login failed");
        return User.withUsername(userId)
                .password((String) u.get("password"))
                .disabled(!"ACTIVE".equals(u.get("status")))
                .accountLocked(((Number) u.get("locked")).intValue() == 1)
                .authorities(authorities(userId))
                .build();
    }

    /** 정지 사용자는 빈 목록. 캐시가 없어 회수가 즉시 반영됨 */
    public List<GrantedAuthority> authorities(String userId) {
        List<String> roles = dao.selectListNoScope("auth.findRoles", userId);
        return roles.stream().<GrantedAuthority>map(SimpleGrantedAuthority::new).toList();
    }

    public void loginFailed(String userId) { dao.updateNoScope("auth.loginFailed", userId); }
    public void loginSucceeded(String userId) { dao.updateNoScope("auth.loginSucceeded", userId); }
}
