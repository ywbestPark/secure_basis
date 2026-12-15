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
    JwtCookieFilter(JwtService jwt, AccountService accounts) { this.jwt = jwt; this.accounts = accounts; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        Cookie cookie = WebUtils.getCookie(req, "ACCESS");
        if (cookie != null) {
            try {
                String userId = jwt.parseUserId(cookie.getValue());
                var roles = accounts.authorities(userId);
                if (!roles.isEmpty()) {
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
