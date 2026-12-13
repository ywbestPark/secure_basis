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
    public String createAccess(String userId) {
        Instant now = Instant.now();
        return Jwts.builder().issuer(ISSUER).subject(userId).issuedAt(Date.from(now))
                .expiration(Date.from(now.plus(Duration.ofMinutes(10)))) // 탈취 피해 시간 제한
                .signWith(key).compact();
    }
    public String parseUserId(String token) {
        return Jwts.parser().verifyWith(key).requireIssuer(ISSUER).build()
                .parseSignedClaims(token).getPayload().getSubject();
    }
}
