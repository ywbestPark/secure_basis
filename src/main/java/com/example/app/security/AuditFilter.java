package com.example.app.security;

import module java.base;

import com.example.app.data.CommonDao;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.slf4j.LoggerFactory;
import org.springframework.web.filter.OncePerRequestFilter;

/** 성공과 실패(401, 403, CSRF 거부 포함)를 모두 기록 */
public class AuditFilter extends OncePerRequestFilter {
    static final String USER = "audit.userId";
    private final CommonDao dao;
    AuditFilter(CommonDao dao) { this.dao = dao; }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        long start = System.currentTimeMillis();
        boolean completed = false;
        try {
            chain.doFilter(req, res);
            completed = true;
        } finally {
            var row = new HashMap<String, Object>();
            row.put("userId", cut((String) req.getAttribute(USER), 50));
            row.put("ip", cut(req.getRemoteAddr(), 45));
            row.put("method", cut(req.getMethod(), 10));
            row.put("path", cut(req.getRequestURI(), 200));
            row.put("status", completed ? res.getStatus() : 500);
            row.put("elapsed", System.currentTimeMillis() - start);
            row.put("note", cut((String) req.getAttribute("audit.note"), 100));
            try {
                dao.updateNoScope("audit.insert", row);
            } catch (RuntimeException e) {   // 기록 실패가 서비스를 멈추지 않게 하고 에러 로그는 남김
                LoggerFactory.getLogger(AuditFilter.class).error("audit insert failed", e);
            }
        }
    }

    private static String cut(String v, int max) {
        return v == null || v.length() <= max ? v : v.substring(0, max);
    }
}
