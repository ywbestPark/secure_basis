package com.example.app.data;

import module java.base;
import java.util.regex.*;
import org.apache.ibatis.mapping.*;

/** 권한 조건이 SQL의 WHERE에 있는지 정적으로 점검. 완전한 증명이 아니라 기본 점검이다 */
final class SqlChecker {
    record Field(String name, String source, String column) {}

    static List<String> verify(BoundSql bound, List<Field> fields, String mode, String scope) {
        List<String> out = new ArrayList<>();
        String sql = bound.getSql();
        List<String> props = bound.getParameterMappings().stream().map(ParameterMapping::getProperty).toList();
        String top = topLevel(sql);
        boolean insert = top.strip().toUpperCase().startsWith("INSERT");
        if (!insert && !sql.contains("/*DS*/")) out.add("권한 마커(/*DS*/) 없음");
        List<Field> needs = insert ? fields : switch (scope) {
            case "ALL" -> List.of();
            case "SELF" -> bySource(fields, "USER_ID");
            default -> bySource(fields, mode.equals("READ") ? "DEPT_ID" : "USER_ID");   // 부서 범위의 쓰기는 본인 것만
        };
        if (needs.isEmpty()) return out;

        if (insert) {
            Matcher m = Pattern.compile("(?is)insert\\s+into\\s+\\S+\\s*\\(([^)]*)\\)").matcher(sql);
            List<String> cols = new ArrayList<>();
            if (m.find()) for (String c : m.group(1).split(",")) cols.add(c.strip().toUpperCase());
            for (Field f : needs) {
                if (!cols.contains(f.column().toUpperCase()) || !props.contains(property(f))) {
                    out.add(f.column() + " 컬럼에 #{" + property(f) + "} 값을 넣지 않음");
                }
            }
            return out;
        }
        Matcher where = Pattern.compile("(?i)\\bWHERE\\b").matcher(top);
        if (!where.find()) { out.add("WHERE 없음"); return out; }
        if (Pattern.compile("(?i)\\bOR\\b").matcher(top.substring(where.end())).find()) out.add("WHERE 최상위에 OR 사용");
        if (Pattern.compile("(?i)\\bUNION\\b").matcher(top).find()) out.add("UNION 사용");
        for (Field f : needs) {
            Matcher m = Pattern.compile("(?i)(?:\\w+\\.)?\\b" + Pattern.quote(f.column()) + "\\s*=\\s*\\?").matcher(top);
            boolean ok = false;
            while (m.find()) {
                if (m.start() < where.end()) continue;
                int index = (int) sql.substring(0, m.end()).chars().filter(c -> c == '?').count() - 1;
                if (index < props.size() && props.get(index).equals(property(f))) ok = true;
            }
            if (!ok) out.add(f.column() + " = #{" + property(f) + "} 조건이 WHERE 최상위에 없음");
        }
        return out;
    }

    static String property(Field f) { return "common.scope." + (f.source().equals("USER_ID") ? "userId" : "deptId"); }
    private static List<Field> bySource(List<Field> all, String source) { return all.stream().filter(f -> f.source().equals(source)).toList(); }

    /** 괄호 안, 문자열, 주석을 공백으로 바꾼 같은 길이의 문자열: 최상위 조건만 남김 */
    static String topLevel(String sql) {
        char[] o = sql.toCharArray(), m = new char[o.length];
        Arrays.fill(m, ' ');
        int depth = 0;
        boolean str = false;
        for (int i = 0; i < o.length; i++) {
            char c = o[i];
            if (str) { if (c == '\'') str = false; continue; }
            if (c == '\'') { str = true; continue; }
            if (c == '/' && i + 1 < o.length && o[i + 1] == '*') {   // 블록 주석은 통째로 건너뜀
                int end = sql.indexOf("*/", i + 2);
                if (end < 0) break;
                i = end + 1;
                continue;
            }
            if (c == '(') { depth++; continue; }
            if (c == ')') { depth--; continue; }
            if (depth == 0) m[i] = c;
        }
        return new String(m);
    }
}
