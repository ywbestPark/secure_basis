package com.example.app.data;

import module java.base;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;

@Repository
public class CommonDao {
    private final SqlSessionTemplate sql;
    private final DataScopeProvider scopes;
    private final ApiRegistry registry;
    public CommonDao(SqlSessionTemplate sql, DataScopeProvider scopes, ApiRegistry registry) {
        this.sql = sql; this.scopes = scopes; this.registry = registry;
    }

    // 업무 SQL: 권한 조건(/*DS*/)이 없거나 이 API에 등록되지 않은 쿼리면 실행 거부
    public <T> List<T> selectList(String id, Scoped p) { guard(id, p); return sql.selectList(id, p); }
    public <T> T selectOne(String id, Scoped p) { guard(id, p); return sql.selectOne(id, p); }
    public int update(String id, Scoped p) { guard(id, p); return sql.update(id, p); }
    // 등록: 소유자는 서버가 주입한 값만 사용
    public int insert(String id, Scoped p) {
        p.getCommon().applyScope(scopes.current());
        checkRegistered(id);
        return sql.insert(id, p);
    }

    // 인증·감사·관리 전용. 코드 리뷰 대상
    public <T> T selectOneNoScope(String id, Object p) { return sql.selectOne(id, p); }
    public <T> List<T> selectListNoScope(String id, Object p) { return sql.selectList(id, p); }
    public int updateNoScope(String id, Object p) { return sql.update(id, p); }

    private void guard(String id, Scoped p) {
        p.getCommon().applyScope(scopes.current());
        checkRegistered(id);
        String text = sql.getConfiguration().getMappedStatement(id).getBoundSql(p).getSql();
        if (!text.contains("/*DS*/")) throw new IllegalStateException("데이터 권한 조건 누락: " + id);
    }

    private void checkRegistered(String id) {
        var attrs = RequestContextHolder.getRequestAttributes();
        if (attrs == null) return;   // 웹 요청이 아닌 경우
        Object apiId = attrs.getAttribute("api.id", RequestAttributes.SCOPE_REQUEST);
        if (apiId == null) return;
        if (!registry.contains((Long) apiId, id)) throw new IllegalStateException("API에 등록되지 않은 쿼리: " + id);
    }
}
