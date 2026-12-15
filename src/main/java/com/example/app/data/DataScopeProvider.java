package com.example.app.data;

import module java.base;
import org.mybatis.spring.SqlSessionTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

@Component
public class DataScopeProvider {
    private final SqlSessionTemplate sql;
    public DataScopeProvider(SqlSessionTemplate sql) { this.sql = sql; }

    public DataScope current() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) throw new IllegalStateException("no user");
        Map<String, String> row = sql.selectOne("auth.findScope", auth.getName());
        if (row == null) throw new IllegalStateException("no data scope");
        return new DataScope(row.get("type"), auth.getName(), row.get("deptId"));
    }
}
