package com.example.app.security;

import module java.base;
import java.security.SecureRandom;
import com.example.app.data.CommonDao;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.json.JsonParserFactory;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.util.UriComponentsBuilder;

/** 구글 로그인(Authorization Code + PKCE). 본인 확인 뒤의 세션 규칙은 비밀번호 로그인과 같음 */
@RestController
@RequestMapping("/api/auth/google")
public class GoogleLoginController {
    private static final String COOKIE = "OAUTH";
    private final String clientId, clientSecret, redirectUri;
    private final JwtService jwt;
    private final CommonDao dao;
    private final AccountService accounts;
    private final RefreshTokenService refresh;
    private final AuthController auth;
    private final MemberService members;
    private final SecureRandom random = new SecureRandom();
    private final RestClient http;

    public GoogleLoginController(@Value("${app.google.client-id}") String clientId,
                                 @Value("${app.google.client-secret}") String clientSecret,
                                 @Value("${app.google.redirect-uri}") String redirectUri,
                                 JwtService jwt, CommonDao dao, AccountService accounts,
                                 RefreshTokenService refresh, AuthController auth, MemberService members) {
        this.clientId = clientId; this.clientSecret = clientSecret; this.redirectUri = redirectUri;
        this.jwt = jwt; this.dao = dao; this.accounts = accounts; this.refresh = refresh; this.auth = auth; this.members = members;
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(5));   // 구글이 응답하지 않아도 오래 붙잡지 않음
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(factory).build();
    }

    @GetMapping("/start")
    public ResponseEntity<Void> start(@RequestParam(required = false) String hl) {
        if (clientId.isBlank()) return ResponseEntity.notFound().build();
        var flow = new JwtService.Flow(random(), random(), random());
        String url = UriComponentsBuilder.fromUriString("https://accounts.google.com/o/oauth2/v2/auth")
                .queryParam("client_id", clientId).queryParam("redirect_uri", redirectUri)
                .queryParam("response_type", "code").queryParam("scope", "openid email")
                .queryParam("state", flow.state()).queryParam("nonce", flow.nonce())
                .queryParam("code_challenge", challenge(flow.verifier())).queryParam("code_challenge_method", "S256")
                .queryParam("prompt", "select_account")   // 공용 기기에서 자동으로 로그인되지 않게
                // 앱에서 고른 언어를 구글 화면에 전달. 형식(ko, en, zh-CN)이 아니면 보내지 않음
                .queryParamIfPresent("hl", Optional.ofNullable(hl).filter(v -> v.matches("[a-z]{2,3}(-[A-Z]{2})?")))
                .build().encode().toUriString();
        return ResponseEntity.status(302).location(URI.create(url))
                .header(HttpHeaders.SET_COOKIE, cookie(jwt.createFlow(flow), Duration.ofMinutes(5))).build();
    }

    @GetMapping("/callback")
    public ResponseEntity<Void> callback(@RequestParam(required = false) String code,
                                         @RequestParam(required = false) String state,
                                         @CookieValue(name = COOKIE, required = false) String saved,
                                         HttpServletRequest request) {
        var headers = new HttpHeaders();
        headers.add(HttpHeaders.SET_COOKIE, cookie("", Duration.ZERO));
        try {
            var flow = jwt.parseFlow(saved);
            if (code == null || !flow.state().equals(state)) throw new IllegalStateException("state");
            String userId = userOf(exchange(code, flow.verifier()), flow.nonce());
            if (userId != null && members.pending(userId)) {   // 승인 전에는 세션을 만들지 않음
                headers.setLocation(URI.create("/?login=pending"));
                return ResponseEntity.status(302).headers(headers).build();
            }
            if (userId == null || accounts.authorities(userId).isEmpty()) throw new IllegalStateException("not allowed");
            request.setAttribute(AuditFilter.USER, userId);
            headers.addAll(HttpHeaders.SET_COOKIE,
                    auth.cookies(refresh.issue(userId, "GOOGLE")).getHeaders().get(HttpHeaders.SET_COOKIE));
            headers.setLocation(URI.create("/#list"));
        } catch (RuntimeException e) {   // 사유는 로그에만 남기고 화면에는 구분해 알려 주지 않음
            LoggerFactory.getLogger(GoogleLoginController.class).warn("google login failed: {}", e.toString());
            AuditNote.add(request, "GOOGLE_FAIL");
            headers.setLocation(URI.create("/?login=fail"));
        }
        return ResponseEntity.status(302).headers(headers).build();
    }

    /** code를 ID 토큰으로 교환. Secret은 서버에서만 사용 */
    private Map<String, Object> exchange(String code, String verifier) {
        var form = new LinkedMultiValueMap<String, String>();
        form.add("code", code);
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        form.add("redirect_uri", redirectUri);
        form.add("grant_type", "authorization_code");
        form.add("code_verifier", verifier);
        String body = http.post().uri("https://oauth2.googleapis.com/token")
                .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().body(String.class);
        String idToken = (String) JsonParserFactory.getJsonParser().parseMap(body).get("id_token");
        // 구글 토큰 주소에서 HTTPS로 직접 받은 값이라 내용 검사로 충분 (화면이 보낸 토큰에는 쓰면 안 됨)
        String payload = new String(Base64.getUrlDecoder().decode(idToken.split("\\.")[1]), StandardCharsets.UTF_8);
        return JsonParserFactory.getJsonParser().parseMap(payload);
    }

    private String userOf(Map<String, Object> c, String nonce) {
        String iss = String.valueOf(c.get("iss"));
        boolean valid = (iss.equals("https://accounts.google.com") || iss.equals("accounts.google.com"))
                && clientId.equals(c.get("aud")) && nonce.equals(c.get("nonce"))
                && ((Number) c.get("exp")).longValue() > Instant.now().getEpochSecond()
                && "true".equals(String.valueOf(c.get("email_verified")));
        if (!valid) throw new IllegalStateException("id token");
        var key = new HashMap<String, Object>(Map.of("provider", "GOOGLE", "uid", c.get("sub"),
                "email", String.valueOf(c.get("email")).toLowerCase(Locale.ROOT)));
        String userId = dao.selectOneNoScope("auth.findIdentity", key);
        if (userId == null && dao.updateNoScope("auth.bindIdentity", key) == 1) {   // 첫 로그인: 고유 ID 고정
            userId = dao.selectOneNoScope("auth.findIdentity", key);
        }
        if (userId == null) userId = members.join("GOOGLE", (String) key.get("uid"), (String) key.get("email"));
        return userId;
    }

    private String random() {
        byte[] b = new byte[32];
        random.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String challenge(String verifier) {
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private String cookie(String value, Duration age) {   // Lax: 구글에서 돌아올 때 쿠키가 전달되어야 함
        return ResponseCookie.from(COOKIE, value).httpOnly(true).secure(true)
                .sameSite("Lax").path("/api/auth/google").maxAge(age).build().toString();
    }
}
