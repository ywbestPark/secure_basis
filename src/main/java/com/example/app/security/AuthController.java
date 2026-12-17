package com.example.app.security;

import module java.base;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.*;
import org.springframework.security.authentication.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class AuthController {
    public record Login(@NotBlank @Size(max = 50) String userId, @NotBlank @Size(max = 64) String password) {}
    private final AuthenticationManager manager;
    private final AccountService accounts;
    private final JwtService jwt;
    private final RefreshTokenService refresh;
    private final SessionService sessions;

    public AuthController(AuthenticationManager manager, AccountService accounts,
                          JwtService jwt, RefreshTokenService refresh,
                          SessionService sessions) {
        this.manager = manager; this.accounts = accounts; this.jwt = jwt; this.refresh = refresh; this.sessions = sessions;
    }

    @GetMapping("/auth/csrf")
    public void csrf(CsrfToken token) { token.getToken(); }

    @GetMapping("/me")   // 권한표에 등록해야 호출 가능
    public Map<String, String> me(Authentication auth) { return Map.of("userId", auth.getName()); }

    @PostMapping("/auth/login")
    public ResponseEntity<Void> login(@Valid @RequestBody Login body,
                                      jakarta.servlet.http.HttpServletRequest request) {
        request.setAttribute(AuditFilter.USER, body.userId());   // 실패한 시도의 ID도 기록
        try {
            manager.authenticate(UsernamePasswordAuthenticationToken.unauthenticated(body.userId(), body.password()));
        } catch (BadCredentialsException e) {
            accounts.loginFailed(body.userId());   // 5회 실패 시 15분 잠금
            throw e;
        }
        accounts.loginSucceeded(body.userId());
        return cookies(refresh.issue(body.userId(), "PASSWORD"));
    }

    @PostMapping("/auth/refresh")
    public ResponseEntity<Void> refresh(@CookieValue(name = "REFRESH", required = false) String token) {
        if (token == null) return ResponseEntity.status(401).build();
        return refresh.rotate(token)
                .filter(i -> !accounts.authorities(i.userId()).isEmpty())  // 정지 사용자 차단
                .map(this::cookies)
                .orElseGet(() -> ResponseEntity.status(401).build());
    }

    /** 본문 없음: 세션 활동 시각 갱신은 JwtCookieFilter가 처리 */
    /** 화면이 임시 저장을 계정별로 나누는 데 사용 */
    @GetMapping("/auth/whoami")
    public Map<String, String> whoami(Authentication auth) {
        boolean admin = auth.getAuthorities().stream().anyMatch(a -> "ADMIN".equals(a.getAuthority()));
        return Map.of("userId", auth.getName(), "admin", admin ? "Y" : "N");   // 메뉴 표시용. 권한 검사는 서버가 함
    }

    @PostMapping("/auth/ping")
    public ResponseEntity<Void> ping() { return ResponseEntity.noContent().build(); }

    @PostMapping("/auth/logout")
    public ResponseEntity<Void> logout(@CookieValue(name = "REFRESH", required = false) String token) {
        if (token != null) refresh.revoke(token);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("ACCESS", "", "/api", Duration.ZERO))
                .header(HttpHeaders.SET_COOKIE, cookie("REFRESH", "", "/api/auth", Duration.ZERO))
                .build();
    }

    ResponseEntity<Void> cookies(RefreshTokenService.Issued i) {
        long left = sessions.remainingSeconds(i.sessionId());
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookie("ACCESS", jwt.createAccess(i.userId(), i.sessionId(), left), "/api", Duration.ofSeconds(Math.min(600, left))))
                .header(HttpHeaders.SET_COOKIE, cookie("REFRESH", i.token(), "/api/auth", Duration.ofSeconds(left)))
                .build();
    }

    private String cookie(String name, String value, String path, Duration age) {
        return ResponseCookie.from(name, value)
                .httpOnly(true).secure(true)   // 스크립트 접근 차단, HTTPS 전용
                .sameSite("Lax").path(path).maxAge(age).build().toString();
    }
}
