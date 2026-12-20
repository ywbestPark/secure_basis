package com.example.app.apiguard;

import module java.base;
import com.example.app.data.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** API 관리 화면의 상세·쿼리 보기·설명 저장. 모두 ADMIN 전용이며 접속 기록(감사 로그)에 남음 */
@RestController
@RequestMapping("/api/admin/apis")
public class ApiDetailController {
    public record DescForm(String description) {}
    // 설명 최대 길이: DB 컬럼(VARCHAR2(300 CHAR))과 같게 맞춤
    private static final int MAX_DESC = 300;
    private static final List<String> SCOPES = List.of("SELF", "DEPT", "ALL");
    static class Bad extends RuntimeException { Bad(String m) { super(m); } }

    private final CommonDao dao;
    private final ApiSqlViewer viewer;
    public ApiDetailController(CommonDao dao, ApiSqlViewer viewer) { this.dao = dao; this.viewer = viewer; }

    /** 개요(설명 포함) + 허용 역할과 데이터 범위 + 필수 필드 + 등록된 쿼리 목록 */
    @GetMapping("/{id}/detail")
    public Map<String, Object> detail(@PathVariable long id) {
        Map<String, Object> api = dao.selectOneNoScope("apiadmin.detail", id);
        if (api == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Map<String, Object> out = new LinkedHashMap<>(api);
        out.put("roles", dao.selectListNoScope("apiadmin.detailRoles", id));
        out.put("fields", dao.selectListNoScope("apiguard.fields", id));
        out.put("queries", dao.selectListNoScope("apiadmin.detailQueries", id));
        return out;
    }

    /** 쿼리 한 건의 SQL. 이 API에 등록된 쿼리만 허용: 임의의 쿼리 ID로 내부(auth 등) SQL을 읽지 못하게 막음 */
    @GetMapping("/{id}/sql")
    public Map<String, Object> sql(@PathVariable long id, @RequestParam String stmt,
                                   @RequestParam(defaultValue = "SELF") String scope,
                                   @RequestParam(defaultValue = "off") String opt) {
        if (!SCOPES.contains(scope) || !(opt.equals("on") || opt.equals("off"))) throw new Bad("잘못된 요청입니다");
        List<String> own = dao.selectListNoScope("apiguard.stmtIds", id);
        if (!own.contains(stmt)) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        try { return viewer.view(stmt, scope, opt.equals("on")); }
        catch (IllegalArgumentException e) { throw new Bad(e.getMessage()); }
    }

    /** 설명(목적) 저장. 빈 문자열이면 지움. 설명은 점검 결과·쿼리 지문과 무관하므로 상태를 바꾸지 않음 */
    @PutMapping("/{id}/description")
    public Map<String, Object> describe(@PathVariable long id, @RequestBody DescForm form) {
        Object exists = dao.selectOneNoScope("apiadmin.find", id);
        if (exists == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        // 줄바꿈·제어 문자는 공백으로 바꿔 한 줄로 저장(화면은 텍스트로만 보여 주므로 HTML 위험 없음)
        String text = form.description() == null ? "" : form.description().replaceAll("[\\p{Cntrl}]", " ").strip();
        if (text.length() > MAX_DESC) throw new Bad("설명은 " + MAX_DESC + "자까지 쓸 수 있습니다");
        if (text.isEmpty()) dao.updateNoScope("apiadmin.deleteDesc", id);
        else dao.updateNoScope("apiadmin.saveDesc", Map.of("id", id, "description", text));
        return Map.of("id", id, "description", text);
    }

    // 화면에 사유를 보여 주기 위해 400과 메시지를 돌려줌
    @ExceptionHandler(Bad.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> bad(Bad e) { return Map.of("message", e.getMessage()); }
}
