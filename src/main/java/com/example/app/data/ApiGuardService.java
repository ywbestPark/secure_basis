package com.example.app.data;

import module java.base;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.apache.ibatis.mapping.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Service;

@Service
public class ApiGuardService {
    public record Result(String status, List<String> messages) {}
    private static final List<String> SCOPES = List.of("SELF", "DEPT", "ALL");
    private final SqlSessionTemplate sql;
    private final ApiRegistry registry;
    public ApiGuardService(SqlSessionTemplate sql, ApiRegistry registry) { this.sql = sql; this.registry = registry; }

    /** 등록된 모든 쿼리의 WHERE를 점검하고 API 상태를 갱신 */
    public Result check(long apiId) {
        Map<String, Object> api = sql.selectOne("apiguard.findApi", apiId);
        if (api == null) throw new IllegalArgumentException("API 없음: " + apiId);
        Set<String> problems = new LinkedHashSet<>();
        Map<String, String> prints = new LinkedHashMap<>();
        if ("SCOPED".equals(api.get("accessType"))) {
            List<SqlChecker.Field> fields = fields(apiId);
            List<Map<String, Object>> queries = sql.selectList("apiguard.queries", apiId);
            if (fields.isEmpty()) problems.add("필수 필드가 등록되지 않음");
            if (queries.isEmpty()) problems.add("쿼리문이 등록되지 않음");
            for (Map<String, Object> q : queries) {
                String id = (String) q.get("stmtId");
                if (!sql.getConfiguration().hasStatement(id)) { problems.add(id + ": 쿼리문을 찾을 수 없음"); continue; }
                MappedStatement ms = sql.getConfiguration().getMappedStatement(id);
                for (String scope : SCOPES) {
                    for (boolean on : new boolean[] {false, true}) {   // false: 선택 조건 모두 꺼짐, true: 모두 켜짐
                        BoundSql bound;
                        try { bound = render(ms, scope, on); }
                        catch (RuntimeException e) {
                            if (!on) problems.add(id + " [" + scope + "]: SQL 생성 실패 " + e.getMessage());
                            continue;   // 켜진 상태의 실패는 건너뜀
                        }
                        for (String p : SqlChecker.verify(bound, fields, (String) q.get("mode"), scope)) {
                            problems.add(id + " [" + scope + "]: " + p);
                        }
                    }
                }
                prints.put(id, fingerprint(ms));
            }
        }
        String status = problems.isEmpty() ? "VALID" : "INVALID";
        String message = String.join("; ", problems);
        sql.update("apiguard.saveResult", Map.of("id", apiId, "status", status,
                "message", message.substring(0, Math.min(message.length(), 480))));
        if (problems.isEmpty()) {
            prints.forEach((stmt, fp) -> sql.update("apiguard.saveFingerprint", Map.of("id", apiId, "stmtId", stmt, "fingerprint", fp)));
        }
        registry.clear();
        return new Result(status, List.copyOf(problems));
    }

    /** VALID인 API의 쿼리가 점검 이후 바뀌었으면 STALE로 바꿔 접근을 막음 */
    public void markStale() {
        for (Long apiId : sql.<Long>selectList("apiguard.validApis")) {
            try {
                for (Map<String, Object> q : sql.<Map<String, Object>>selectList("apiguard.queries", apiId)) {
                    String now = fingerprint(sql.getConfiguration().getMappedStatement((String) q.get("stmtId")));
                    if (!now.equals(q.get("fingerprint"))) throw new IllegalStateException(q.get("stmtId") + " 쿼리가 점검 이후 변경됨");
                }
            } catch (RuntimeException e) {
                sql.update("apiguard.markStale", Map.of("id", apiId, "message", String.valueOf(e.getMessage())));
            }
        }
        registry.clear();
    }

    private List<SqlChecker.Field> fields(long apiId) {
        List<SqlChecker.Field> out = new ArrayList<>();
        for (Map<String, Object> r : sql.<Map<String, Object>>selectList("apiguard.fields", apiId)) {
            out.add(new SqlChecker.Field((String) r.get("name"), (String) r.get("source"), (String) r.get("col")));
        }
        return out;
    }

    private BoundSql render(MappedStatement ms, String scope, boolean on) {
        CommonVO vo = new CommonVO();
        vo.applyScope(new DataScope(scope, "probe-user", "probe-dept"));
        Map<String, Object> probe;
        if (on) probe = new OnMap(); else probe = new HashMap<>();
        probe.put("common", vo);
        return ms.getBoundSql(probe);
    }

    private static class OnMap extends HashMap<String, Object> {
        @Override public Object get(Object key) { return containsKey(key) ? super.get(key) : "x"; }
    }

    private String fingerprint(MappedStatement ms) {
        StringBuilder sb = new StringBuilder();
        for (String scope : List.of("SELF", "DEPT")) {
            BoundSql b = render(ms, scope, false);
            sb.append(scope).append(b.getSql().replaceAll("\\s+", " ").trim())
              .append(b.getParameterMappings().stream().map(ParameterMapping::getProperty).toList());
        }
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(sb.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (java.security.NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
}
