package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/** 접속 기록(SEC_AUDIT_LOG) 조회. ADMIN 전용이며, 이 조회 자체도 접속 기록에 남음 */
@RestController
@RequestMapping("/api/admin/audit")
public class AuditViewController {
    // 한 번에 주는 건수: 휴대폰 화면과 응답 크기를 고려해 작게 두고, 더 보기로 이어 봄
    private static final int PAGE = 30;
    // 허용 기간(시간): 0은 전체(보관 기간 90일 안). 그 밖의 값은 거절해 임의의 큰 범위 조회를 막음
    private static final Set<Integer> HOURS = Set.of(0, 1, 24, 168);
    static class Bad extends RuntimeException { Bad(String m) { super(m); } }

    private final CommonDao dao;
    public AuditViewController(CommonDao dao) { this.dao = dao; }

    /** before: 직전 응답의 next 값(기록 번호). 이 번호보다 오래된 기록을 이어서 줌 */
    @GetMapping
    public Map<String, Object> list(@RequestParam(defaultValue = "24") int hours,
                                    @RequestParam(defaultValue = "false") boolean errorOnly,
                                    @RequestParam(required = false) String user,
                                    @RequestParam(required = false) String path,
                                    @RequestParam(required = false) Long before) {
        if (!HOURS.contains(hours)) throw new Bad("잘못된 기간입니다");
        String u = clean(user, 50);
        String p = clean(path, 100);
        Map<String, Object> q = new HashMap<>();
        q.put("hours", hours);
        q.put("errorOnly", errorOnly);
        q.put("limit", PAGE + 1);   // 한 건 더 받아 '더 있는지'만 확인
        if (u != null) q.put("userId", u);
        if (p != null) q.put("pathLike", "%" + escape(p) + "%");
        if (before != null) q.put("before", before);
        List<Map<String, Object>> rows = dao.selectListNoScope("audit.search", q);
        boolean more = rows.size() > PAGE;
        List<Map<String, Object>> items = more ? rows.subList(0, PAGE) : rows;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("next", more ? items.get(items.size() - 1).get("id") : null);
        return out;
    }

    /** 앞뒤 공백과 제어 문자를 지우고, 비었으면 null, 너무 길면 거절 */
    private static String clean(String v, int max) {
        if (v == null) return null;
        String t = v.replaceAll("[\\p{Cntrl}]", "").strip();
        if (t.isEmpty()) return null;
        if (t.length() > max) throw new Bad("검색어가 너무 깁니다");
        return t;
    }

    /** LIKE 의 특수문자(% _ \)를 글자 그대로 찾도록 막음. 쿼리의 ESCAPE 문자와 같아야 함 */
    private static String escape(String v) {
        return v.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_");
    }

    // 화면에 사유를 보여 주기 위해 400과 메시지를 돌려줌
    @ExceptionHandler(Bad.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> bad(Bad e) { return Map.of("message", e.getMessage()); }
}
