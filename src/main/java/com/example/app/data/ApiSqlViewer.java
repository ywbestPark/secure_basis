package com.example.app.data;

import module java.base;
import org.apache.ibatis.mapping.*;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Component;

/** 관리자 화면의 '쿼리 보기'. 등록된 쿼리문을 권한 점검과 같은 방식으로 펼쳐서 보여 줌(DB 값이 아니라 실제 실행되는 SQL) */
@Component
public class ApiSqlViewer {
    private final SqlSessionTemplate sql;
    public ApiSqlViewer(SqlSessionTemplate sql) { this.sql = sql; }

    /** scope: SELF/DEPT/ALL(점검 때 쓰는 가짜 사용자 기준), optional: true면 선택 조건(if)을 모두 켠 모양 */
    public Map<String, Object> view(String stmtId, String scope, boolean optional) {
        var config = sql.getConfiguration();
        if (!config.hasStatement(stmtId)) throw new IllegalArgumentException("쿼리문을 찾을 수 없습니다");
        MappedStatement ms = config.getMappedStatement(stmtId);
        CommonVO vo = new CommonVO();
        vo.applyScope(new DataScope(scope, "probe-user", "probe-dept"));
        Map<String, Object> probe;
        if (optional) probe = new OnMap(); else probe = new HashMap<>();
        probe.put("common", vo);
        BoundSql bound;
        try { bound = ms.getBoundSql(probe); }
        catch (RuntimeException e) { throw new IllegalArgumentException("이 조건으로는 SQL을 만들 수 없습니다"); }
        // 줄마다 앞뒤 공백을 지우고 빈 줄을 없앰: 휴대폰 화면에서 읽기 쉽게
        String text = bound.getSql().lines().map(String::strip).filter(l -> !l.isEmpty()).collect(Collectors.joining("\n"));
        List<String> params = bound.getParameterMappings().stream().map(ParameterMapping::getProperty).toList();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("stmtId", stmtId);
        out.put("type", ms.getSqlCommandType().name());
        out.put("scope", scope);
        out.put("optional", optional);
        out.put("sql", text);
        out.put("params", params);
        return out;
    }

    private static class OnMap extends HashMap<String, Object> {
        @Override public Object get(Object key) { return containsKey(key) ? super.get(key) : "x"; }
    }
}
