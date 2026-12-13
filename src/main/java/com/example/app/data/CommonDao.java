package com.example.app.data;

import module java.base;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.stereotype.Repository;

/** 1단계: 권한 범위가 필요 없는 인증용 SQL만. 데이터 범위 가드는 게시판과 함께 추가 */
@Repository
public class CommonDao {
    private final SqlSessionTemplate sql;
    public CommonDao(SqlSessionTemplate sql) { this.sql = sql; }
    public <T> T selectOneNoScope(String id, Object p) { return sql.selectOne(id, p); }
    public <T> List<T> selectListNoScope(String id, Object p) { return sql.selectList(id, p); }
    public int updateNoScope(String id, Object p) { return sql.update(id, p); }
}
