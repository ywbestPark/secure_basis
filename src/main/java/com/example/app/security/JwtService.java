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
    public Access parse(String token) {
        var claims = Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build()
                .parseSignedClaims(token).getPayload();
        return new Access(claims.getSubject(), claims.get("sid", String.class));
    }
}
