package com.example.app.board;

import module java.base;
import java.util.regex.Pattern;

/** 저장 전에 비밀값과 개인정보를 가림. 모든 형태를 잡지는 못하므로 게시 전 확인 필요 */
public final class Masker {
    private record Rule(Pattern pattern, String replacement) {}
    private static Rule rule(String regex, String to) { return new Rule(Pattern.compile(regex), to); }
    private static final List<Rule> RULES = List.of(
        rule("(?s)-----BEGIN [A-Z ]*PRIVATE KEY-----.*?-----END [A-Z ]*PRIVATE KEY-----", "[개인키 삭제]"),
        rule("eyJ[\\w-]+\\.[\\w-]+\\.[\\w-]+", "[JWT]"),
        rule("(ghp_|github_pat_)\\w+", "[GitHub 토큰]"),
        rule("\\{bcrypt\\}\\$2[aby]\\$[\\w./$]+", "{bcrypt}****"),
        rule("(\\w+/)\"[^\"\\n]*\"@", "$1\"****\"@"),                 // sql 접속 문자열
        rule("(?i)(identified\\s+by\\s+)\"[^\"\\n]*\"", "$1\"****\""),
        rule("(?i)((?:password|passwd|pwd|secret|token|api[_-]?key|비밀번호|패스워드)\\w*[\"']?[ \\t]*[=:][ \\t]*)(?!\\$\\{)(\"[^\"\\n]*\"|'[^'\\n]*'|[^\\s,;]+)", "$1****"),
        rule("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+", "[이메일]"),
        rule("01[016789][- ]?\\d{3,4}[- ]?\\d{4}", "[전화번호]"),
        rule("\\b\\d{6}-[1-8]\\d{6}\\b", "[주민번호]"),
        rule("ocid1\\.[\\w.-]+", "[OCID]"),
        rule("\\b(?!127\\.|10\\.|192\\.168\\.|0\\.0\\.0\\.0)(\\d{1,3}\\.){3}\\d{1,3}\\b", "[IP]"));

    public static String mask(String text) {
        for (Rule r : RULES) text = r.pattern().matcher(text).replaceAll(r.replacement());
        return text;
    }
}
