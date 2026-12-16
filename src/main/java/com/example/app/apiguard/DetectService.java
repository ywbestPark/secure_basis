package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 감사 로그를 주기적으로 분석해 기록만 함(관찰 모드). 요청은 차단하지 않음 */
@Service
public class DetectService {
    @Configuration
    @EnableScheduling
    static class Scheduling {}

    private final CommonDao dao;
    public DetectService(CommonDao dao) { this.dao = dao; }

    // 20초 간격: 1분 기준의 짧은 폭주를 놓치는 일을 줄임. 첫 실행은 기동이 끝난 뒤
    @Scheduled(initialDelay = 60_000, fixedDelay = 20_000)
    public synchronized void scan() {   // synchronized: 동시에 돌면 같은 사건이 두 줄로 생김
        List<Map<String, Object>> rules = dao.selectListNoScope("detect.rules", Map.of());
        for (Map<String, Object> rule : rules) {
            if (!"Y".equals(rule.get("useYn"))) continue;
            try { scan(rule); }
            catch (RuntimeException e) {   // 한 기준의 실패가 다른 기준을 멈추지 않게
                LoggerFactory.getLogger(DetectService.class).error("detect failed: {}", rule.get("id"), e);
            }
        }
    }

    private void scan(Map<String, Object> rule) {
        List<Map<String, Object>> hits = dao.selectListNoScope("detect.hits", rule);
        for (Map<String, Object> hit : hits) {
            var row = new HashMap<String, Object>(hit);
            row.put("id", rule.get("id"));
            row.put("threshold", rule.get("threshold"));
            if (dao.updateNoScope("detect.extendEvent", row) == 0) dao.updateNoScope("detect.addEvent", row);
        }
    }
}
