package com.example.app.security;

import module java.base;
import jakarta.servlet.http.HttpServletRequest;

/** 감사 로그의 비고란에 남길 표시를 모음 */
public final class AuditNote {
    public static void add(HttpServletRequest req, String note) {
        Object old = req.getAttribute("audit.note");
        req.setAttribute("audit.note", old == null ? note : old + "," + note);
    }
}
