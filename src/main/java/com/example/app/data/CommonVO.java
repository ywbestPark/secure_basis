package com.example.app.data;

import module java.base;
public class CommonVO {
    private DataScope scope;                      // 서버(CommonDao)만 주입
    public DataScope getScope() { return scope; }
    void applyScope(DataScope scope) { this.scope = scope; }
}
