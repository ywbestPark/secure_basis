package com.example.app.security;

import module java.base;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import javax.crypto.SecretKey;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class JwtService {
    private static final String ISSUER = "secure-app";
    private final SecretKey key;
    public JwtService(@Value("${app.jwt.secret}") String secret) {
        this.key = Keys.hmacShaKeyFor(Base64.getDecoder().decode(secret));
    }
    public record Access(String userId, String sessionId) {}

    /** 10분짜리지만 세션 만료(4시간)를 넘지 않음 */
    public String createAccess(String userId, String sessionId, long sessionSeconds) {
        Instant now = Instant.now();
        return Jwts.builder().issuer(ISSUER).subject(userId).claim("sid", sessionId).issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(Math.min(600, sessionSeconds))))
                .signWith(key).compact();
    }
    public record Flow(String state, String nonce, String verifier) {}
    private static final String FLOW = "secure-app-oauth";   // 발급자를 달리해 Access 토큰으로 쓸 수 없게 함

    /** 구글로 다녀오는 동안 쿠키에 보관하는 값. 서명해서 조작 방지, 5분 유효 */
    public String createFlow(Flow f) {
        return Jwts.builder().issuer(FLOW).claim("state", f.state()).claim("nonce", f.nonce()).claim("verifier", f.verifier())
                .expiration(Date.from(Instant.now().plusSeconds(300))).signWith(key).compact();
    }
    public Flow parseFlow(String token) {
        var c = Jwts.parser().verifyWith(key).requireIssuer(FLOW).build().parseSignedClaims(token).getPayload();
        return new Flow(c.get("state", String.class), c.get("nonce", String.class), c.get("verifier", String.class));
    }
    public Access parse(String token) {
        var claims = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build()
                .parseSignedClaims(token).getPayload();
        return new Access(claims.getSubject(), claims.get("sid", String.class));
    }
}
