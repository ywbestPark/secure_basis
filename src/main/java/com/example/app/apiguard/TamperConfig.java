package com.example.app.apiguard;

import module java.base;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.bind.annotation.ControllerAdvice;

@Configuration
public class TamperConfig implements WebMvcConfigurer {
    private final TamperDetector detector;
    public TamperConfig(TamperDetector detector) { this.detector = detector; }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {   // GET 등의 쿼리 파라미터 검사
        registry.addInterceptor(new org.springframework.web.servlet.HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest req, jakarta.servlet.http.HttpServletResponse res, Object handler) {
                detector.scanParams(req);
                return true;
            }
        }).addPathPatterns("/api/**");
    }

    /** 요청 본문(POST, PUT)을 객체로 바꾼 직후 검사. AOP 의존성 없이 같은 효과 */
    @ControllerAdvice
    public static class BodyAdvice extends RequestBodyAdviceAdapter {
        private final TamperDetector detector;
        public BodyAdvice(TamperDetector detector) { this.detector = detector; }

        @Override
        public boolean supports(MethodParameter p, java.lang.reflect.Type t, Class<? extends HttpMessageConverter<?>> c) { return true; }

        @Override
        public Object afterBodyRead(Object body, HttpInputMessage in, MethodParameter p, java.lang.reflect.Type t,
                                    Class<? extends HttpMessageConverter<?>> c) {
            if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes a) detector.scanBody(body, a.getRequest());
            return body;
        }
    }
}
