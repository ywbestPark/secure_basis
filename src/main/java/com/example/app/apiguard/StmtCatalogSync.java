package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.mybatis.spring.SqlSessionTemplate;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 앱이 켜질 때 MyBatis의 쿼리 ID를 SEC_STMT에 저장. 저장은 목록일 뿐 사용 허가가 아님 */
@Component
public class StmtCatalogSync implements ApplicationRunner {
    // 업무 화면에서 고르면 안 되는 내부용 namespace
    private static final Set<String> INTERNAL = Set.of("auth", "audit", "apiguard", "stmt", "apiadmin", "detect", "share");
    private final CommonDao dao;
    private final SqlSessionTemplate sql;
    private final TransactionTemplate tx;

    public StmtCatalogSync(CommonDao dao, SqlSessionTemplate sql, PlatformTransactionManager manager) {
        this.dao = dao; this.sql = sql; this.tx = new TransactionTemplate(manager);
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            // 중간에 실패하면 전부 되돌림: 목록이 반만 '사용 안 함'이 되지 않게
            tx.executeWithoutResult(status -> sync());
        } catch (RuntimeException e) {   // 목록 저장 실패가 서비스 기동을 막지 않게 함
            LoggerFactory.getLogger(StmtCatalogSync.class).error("statement sync failed", e);
        }
    }

    private void sync() {
        var config = sql.getConfiguration();
        dao.updateNoScope("stmt.disableAll", Map.of());
        int count = 0;
        for (String id : List.copyOf(config.getMappedStatementNames())) {
            // 점 없는 것은 짧은 별칭, '!'는 selectKey 보조 쿼리, zzguard는 테스트용
            if (!id.contains(".") || id.contains("!") || id.startsWith("zzguard.")) continue;
            String namespace = id.substring(0, id.lastIndexOf('.'));
            dao.updateNoScope("stmt.save", Map.of(
                    "id", id,
                    "type", config.getMappedStatement(id).getSqlCommandType().name(),
                    "internal", INTERNAL.contains(namespace) ? "Y" : "N"));
            count++;
        }
        LoggerFactory.getLogger(StmtCatalogSync.class).info("statement sync: {}", count);
    }
}
