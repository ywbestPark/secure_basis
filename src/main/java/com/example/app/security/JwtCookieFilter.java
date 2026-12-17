package com.example.app.security;

import module java.base;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.WebUtils;

public class JwtCookieFilter extends OncePerRequestFilter {
    private final JwtService jwt;
    private final AccountService accounts;
    private final SessionService sessions;
    JwtCookieFilter(JwtService jwt, AccountService accounts, SessionService sessions) {
        this.jwt = jwt; this.accounts = accounts; this.sessions = sessions;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        Cookie cookie = WebUtils.getCookie(req, "ACCESS");
        if (cookie != null) {
            try {
                var access = jwt.parse(cookie.getValue());
                String userId = access.userId();
                var roles = accounts.authorities(userId);
                // 요청마다 확인: 30분 미사용, 4시간 초과, 로그아웃이면 토큰이 남아 있어도 거부
                if (!roles.isEmpty() && sessions.touch(access.sessionId(), userId)) {
                    var context = SecurityContextHolder.createEmptyContext();
                    context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(userId, null, roles));
                    SecurityContextHolder.setContext(context);
                    req.setAttribute(AuditFilter.USER, userId);
                }
            } catch (JwtException | IllegalArgumentException e) {
                SecurityContextHolder.clearContext(); // 위조·만료는 미인증
            }
        }
        chain.doFilter(req, res);
    }
}
