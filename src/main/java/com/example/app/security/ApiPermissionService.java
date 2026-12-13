package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.http.server.PathContainer;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.web.util.pattern.PathPatternParser;

@Service
public class ApiPermissionService {
    private final CommonDao dao;
    public ApiPermissionService(CommonDao dao) { this.dao = dao; }

    /** 일치하는 등록이 없으면 거부 */
    public boolean isAllowed(Collection<? extends GrantedAuthority> auth, String method, String path) {
        if (auth.isEmpty()) return false;
        List<String> patterns = dao.selectListNoScope("auth.findApis", Map.of(
                "method", method,
                "roles", auth.stream().map(GrantedAuthority::getAuthority).toList()));
        PathContainer target = PathContainer.parsePath(path);
        return patterns.stream()
                .anyMatch(p -> PathPatternParser.defaultInstance.parse(p).matches(target));
    }
}
