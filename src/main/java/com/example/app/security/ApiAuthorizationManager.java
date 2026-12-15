package com.example.app.security;

import module java.base;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;
import org.springframework.stereotype.Component;

@Component
public class ApiAuthorizationManager implements AuthorizationManager<RequestAuthorizationContext> {
    private final ApiPermissionService permissions;
    public ApiAuthorizationManager(ApiPermissionService permissions) { this.permissions = permissions; }

    @Override
    public AuthorizationResult authorize(Supplier<? extends Authentication> auth, RequestAuthorizationContext ctx) {
        Authentication user = auth.get();
        if (user == null || !user.isAuthenticated() || user instanceof AnonymousAuthenticationToken) {
            return new AuthorizationDecision(false);
        }
        var req = ctx.getRequest();
        String path = req.getRequestURI().substring(req.getContextPath().length());
        Long apiId = permissions.authorize(user.getAuthorities(), req.getMethod(), path, req);
        if (apiId == null) return new AuthorizationDecision(false);
        req.setAttribute("api.id", apiId);   // 이후 쿼리 실행 시 "이 API에 등록된 쿼리인지" 확인하는 데 사용
        return new AuthorizationDecision(true);
    }
}
