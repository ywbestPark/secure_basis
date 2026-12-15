package com.example.app.data;

import module java.base;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Component;

/** API별로 등록된 쿼리문 ID. 60초 동안 보관 */
@Component
public class ApiRegistry {
    private record Entry(Set<String> ids, long loadedAt) {}
    private final SqlSessionTemplate sql;
    private final Map<Long, Entry> cache = new ConcurrentHashMap<>();
    public ApiRegistry(SqlSessionTemplate sql) { this.sql = sql; }

    public boolean contains(long apiId, String stmtId) {
        Entry e = cache.get(apiId);
        if (e == null || System.currentTimeMillis() - e.loadedAt() > 60_000) {
            e = new Entry(new HashSet<>(sql.<String>selectList("apiguard.stmtIds", apiId)), System.currentTimeMillis());
            cache.put(apiId, e);
        }
        return e.ids().contains(stmtId);
    }
    public void clear() { cache.clear(); }
}
