package com.example.app.apiguard;

import module java.base;
import com.example.app.data.ApiGuardService;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

/** 앱이 켜질 때 점검 이후 쿼리가 바뀐 API를 STALE로 표시 */
@Component
public class StaleScanner implements ApplicationRunner {
    private final ApiGuardService guard;
    public StaleScanner(ApiGuardService guard) { this.guard = guard; }

    @Override
    public void run(ApplicationArguments args) {
        try { guard.markStale(); }
        catch (RuntimeException e) { LoggerFactory.getLogger(StaleScanner.class).error("stale scan failed", e); }
    }
}
