package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** 접속 기록과 탐지 기록 중 보관 기간이 지난 행을 지움. 기간은 app.retention.audit-days(기본 90일) */
@Service
public class RetentionService {
    private static final Logger log = LoggerFactory.getLogger(RetentionService.class);

    // 한 번에 지우는 건수: 한 번의 삭제가 커지면 DB 잠금이 길어지고,
    // 같은 스케줄러 스레드를 쓰는 탐지 스캔(20초 간격)이 밀리므로 작게 나눔
    private static final int BATCH = 1_000;
    // 한 번 실행에서 반복할 최대 횟수(= 최대 100만 건). 오류로 끝없이 도는 일을 막는 상한
    private static final int MAX_BATCHES = 1_000;
    // 설정을 잘못 적어(0 등) 기록이 통째로 지워지는 사고를 막는 하한
    private static final int MIN_DAYS = 7;

    private final CommonDao dao;
    private final int days;

    public RetentionService(CommonDao dao, @Value("${app.retention.audit-days:90}") int days) {
        this.dao = dao;
        if (days < MIN_DAYS) log.warn("app.retention.audit-days={} is too small, using {}", days, MIN_DAYS);
        this.days = Math.max(days, MIN_DAYS);
    }

    // 첫 실행은 기동 5분 뒤, 이후 끝난 시점부터 6시간 간격.
    // 하루 한 번 고정 시각 방식은 그 시각에 서버가 꺼져 있으면 건너뛰므로,
    // 재시작이 잦아도 따라잡는 간격 방식을 씀. 지울 게 없으면 색인 한 번 확인으로 끝나 부담이 없음
    @Scheduled(initialDelay = 300_000, fixedDelay = 21_600_000)
    public synchronized void purge() {
        int audit = deleteOld("audit.purge");
        int detect = deleteOld("detect.purge");
        log.info("retention: deleted audit={} detect={} (older than {} days)", audit, detect, days);
        // 만료된 리프레시 토큰·세션 정리(만료 후 1일 경과분). 토큰 → 세션 순서
        int token = deleteOld("auth.purgeExpiredTokens");
        int session = deleteOld("auth.purgeExpiredSessions");
        log.info("retention: deleted token={} session={} (expired more than 1 day)", token, session);
    }

    private int deleteOld(String id) {
        int total = 0;
        try {
            for (int i = 0; i < MAX_BATCHES; i++) {
                int n = dao.updateNoScope(id, Map.of("days", days, "batch", BATCH));
                total += n;
                if (n < BATCH) break;   // 남은 게 한 묶음보다 적으면 끝
            }
        } catch (RuntimeException e) {  // 한쪽 실패가 다른 쪽 삭제를 막지 않게
            log.error("retention failed: {}", id, e);
        }
        return total;
    }
}
