package com.example.app.data;

import module java.base;
public class DataScope {
    public final String type, userId, deptId;   // ALL, DEPT, SELF
    public DataScope(String type, String userId, String deptId) {
        this.type = type; this.userId = userId; this.deptId = deptId;
    }
}
