package com.example.app.apiguard;

import module java.base;
import com.example.app.security.AuditNote;
import jakarta.servlet.http.HttpServletRequest;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Component;

/** 서버가 채우는 필드를 화면이 보냈는지 감지: 값은 무시되고 감사 로그에 TAMPER로 남음 */
@Component
public class TamperDetector {
    private final SqlSessionTemplate sql;
    private volatile Set<String> names = Set.of();
    private volatile long loadedAt;
    public TamperDetector(SqlSessionTemplate sql) { this.sql = sql; }

    public void refresh() { loadedAt = 0; }
    private Set<String> names() {
        if (System.currentTimeMillis() - loadedAt > 60_000) {
            names = new HashSet<>(sql.<String>selectList("apiguard.fieldNames"));
            loadedAt = System.currentTimeMillis();
        }
        return names;
    }

    public void scanParams(HttpServletRequest req) {
        for (String p : Collections.list(req.getParameterNames())) {
            if (names().contains(p.toLowerCase())) AuditNote.add(req, "TAMPER:" + p.toLowerCase());
        }
    }

    public void scanBody(Object body, HttpServletRequest req) {
        if (body == null || body.getClass().getName().startsWith("java.")) return;
        for (var f : body.getClass().getDeclaredFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || !names().contains(f.getName().toLowerCase())) continue;
            try {
                f.setAccessible(true);
                if (f.get(body) != null) AuditNote.add(req, "TAMPER:" + f.getName().toLowerCase());
            } catch (ReflectiveOperationException | RuntimeException e) { /* 읽을 수 없으면 건너뜀 */ }
        }
    }
}
