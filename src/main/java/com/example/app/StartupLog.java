package com.example.app;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringBootVersion;
import org.springframework.stereotype.Component;

/**
 * 시작할 때 실제 구동 버전을 로그 파일에도 남김.
 * 배너는 로그 파일에 기록되지 않으므로, 보안 점검 때 파일만 봐도 버전을 알 수 있게 함
 */
@Component
class StartupLog implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(StartupLog.class);
    private final String tomcat;

    StartupLog(@Value("${app.tomcat.version:unknown}") String tomcat) { this.tomcat = tomcat; }

    @Override
    public void run(ApplicationArguments args) {
        log.info("runtime versions: tomcat={}, java={}, spring-boot={}",
                tomcat, System.getProperty("java.version"), SpringBootVersion.getVersion());
    }
}
