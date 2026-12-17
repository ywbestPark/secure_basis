package com.example.app;

import com.example.app.security.JwtService;
import com.example.app.security.SessionService;

/** 테스트용 로그인: 세션을 만들고 Access 토큰 발급 */
final class TestAuth {
    static String access(SessionService sessions, JwtService jwt, String userId) {
        return jwt.createAccess(userId, sessions.open(userId, "PASSWORD"), 600);
    }
}
