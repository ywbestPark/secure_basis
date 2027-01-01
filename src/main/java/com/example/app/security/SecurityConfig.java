package com.example.app.security;

import module java.base;
import org.springframework.context.annotation.*;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.*;
import org.springframework.security.authentication.dao.DaoAuthenticationProvider;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.*;

@Configuration
@EnableWebSecurity
public class SecurityConfig {
    @Bean
    SecurityFilterChain chain(HttpSecurity http, ApiAuthorizationManager apiAuth,
                              JwtService jwt, AccountService accounts, SessionService sessions,
                              com.example.app.data.CommonDao dao) throws Exception {
        http.csrf(csrf -> csrf.spa())  // 쿠키 인증이므로 CSRF 방어 필수
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .authorizeHttpRequests(a -> a
                .dispatcherTypeMatchers(jakarta.servlet.DispatcherType.ERROR).permitAll() // 403·400이 401로 바뀌지 않게
                .requestMatchers("/api/auth/csrf", "/api/auth/login", "/api/auth/refresh", "/api/auth/logout",
                        "/api/auth/signup", "/api/auth/google/start", "/api/auth/google/callback").permitAll()
                .requestMatchers(org.springframework.http.HttpMethod.GET, "/api/i18n", "/api/i18n/*").permitAll()   // 로그인 화면 번역
                .requestMatchers("/api/auth/ping", "/api/auth/whoami", "/api/auth/password").authenticated()   // 글 입력 중 "사용 중" 신호
                .requestMatchers("/api/**").access(apiAuth)
                .anyRequest().denyAll())
            .addFilterBefore(new JwtCookieFilter(jwt, accounts, sessions), UsernamePasswordAuthenticationFilter.class);
        http.addFilterBefore(new AuditFilter(dao), org.springframework.security.web.csrf.CsrfFilter.class);
        return http.build();
    }
    @Bean
    PasswordEncoder passwordEncoder() { return PasswordEncoderFactories.createDelegatingPasswordEncoder(); }
    @Bean
    AuthenticationManager authenticationManager(AccountService users, PasswordEncoder encoder) {
        var provider = new DaoAuthenticationProvider(users);
        provider.setPasswordEncoder(encoder);
        return new ProviderManager(provider);
    }
}
