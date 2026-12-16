package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** API 등록·수정. 화면 값은 믿지 않고 서버에서 다시 확인 */
@Service
public class ApiAdminService {
    public record Form(String method, String pattern, String accessType, List<String> stmtIds, List<String> roles) {}
    public static class BadInput extends RuntimeException { BadInput(String m) { super(m); } }

    // 첫 마디는 고정 글자만, 와일드카드(*) 금지: 새 패턴이 다른 API를 덮어 열어 주지 않게
    private static final Pattern URL = Pattern.compile("/api/[a-z0-9-]+(/([a-z0-9-]+|\\{[a-zA-Z]+\\}))*");
    private final CommonDao dao;
    public ApiAdminService(CommonDao dao) { this.dao = dao; }

    public Map<String, Object> options() {
        return Map.of("statements", dao.selectListNoScope("apiadmin.statements", Map.of()),
                      "codes", dao.selectListNoScope("apiadmin.codes", Map.of()),
                      "roles", dao.selectListNoScope("apiadmin.roles", Map.of()));
    }

    public Map<String, Object> find(long id) {
        Map<String, Object> api = dao.selectOneNoScope("apiadmin.find", id);
        if (api == null) throw new BadInput("API가 없습니다");
        var out = new HashMap<String, Object>(api);
        out.put("stmtIds", dao.selectListNoScope("apiadmin.apiStmts", id));
        out.put("roles", dao.selectListNoScope("apiadmin.apiRoles", id));
        return out;
    }

    /** id가 null이면 등록. 하나라도 실패하면 전부 되돌림 */
    @Transactional
    public long save(Long id, Form f) {
        if (f.method() == null || f.pattern() == null || f.accessType() == null) throw new BadInput("필수 값이 없습니다");
        List<Map<String, Object>> codes = dao.selectListNoScope("apiadmin.codes", Map.of());
        requireCode(codes, "HTTP_METHOD", f.method());
        requireCode(codes, "ACCESS_TYPE", f.accessType());
        if (f.pattern().length() > 200 || !URL.matcher(f.pattern()).matches()) throw new BadInput("주소 형식이 잘못됐습니다");
        protect(f.pattern());
        if (id != null) protect((String) find(id).get("pattern"));   // 관리·인증 API는 화면에서 수정 금지
        Integer same = dao.selectOneNoScope("apiadmin.duplicate",
                Map.of("method", f.method(), "pattern", f.pattern(), "id", id == null ? -1L : id));
        if (same > 0) throw new BadInput("같은 방식과 주소의 API가 있습니다");

        boolean scoped = f.accessType().equals("SCOPED");
        Set<String> stmts = new LinkedHashSet<>(Objects.requireNonNullElse(f.stmtIds(), List.of()));
        Set<String> roles = new LinkedHashSet<>(Objects.requireNonNullElse(f.roles(), List.of()));
        if (scoped && stmts.isEmpty()) throw new BadInput("쿼리문을 선택하세요");
        if (roles.isEmpty()) throw new BadInput("역할을 선택하세요");
        List<String> known = dao.selectListNoScope("apiadmin.roles", Map.of());
        if (!known.containsAll(roles)) throw new BadInput("없는 역할입니다");

        long apiId = id != null ? id : dao.<Long>selectOneNoScope("apiadmin.nextId", Map.of());
        var api = Map.of("id", apiId, "method", f.method(), "pattern", f.pattern(), "accessType", f.accessType());
        dao.updateNoScope(id == null ? "apiadmin.insertApi" : "apiadmin.updateApi", api);
        for (String del : List.of("apiadmin.deleteFields", "apiadmin.deleteQueries", "apiadmin.deleteRoles")) {
            dao.updateNoScope(del, apiId);
        }
        for (String role : roles) dao.updateNoScope("apiadmin.insertRole", Map.of("id", apiId, "role", role));
        if (!scoped) return apiId;

        // 필수 필드는 코드 테이블 전체를 적용: 빠뜨리면 해당 권한 범위가 점검되지 않음
        Set<String> sources = new HashSet<>();
        for (Map<String, Object> c : codes) {
            if (!"REQ_FIELD".equals(c.get("group"))) continue;
            sources.add((String) c.get("attr1"));
            dao.updateNoScope("apiadmin.insertField",
                    Map.of("id", apiId, "name", c.get("code"), "source", c.get("attr1"), "col", c.get("attr2")));
        }
        if (!sources.containsAll(List.of("USER_ID", "DEPT_ID"))) throw new BadInput("필수 필드 코드가 부족합니다");
        for (String stmt : stmts) {
            String type = dao.selectOneNoScope("apiadmin.stmtType", stmt);
            if (type == null) throw new BadInput("선택할 수 없는 쿼리: " + stmt);
            // 읽기/쓰기는 서버가 SQL 종류로 결정: 쓰기를 읽기로 속이면 권한이 넓어짐
            dao.updateNoScope("apiadmin.insertQuery",
                    Map.of("id", apiId, "stmtId", stmt, "mode", type.equals("SELECT") ? "READ" : "WRITE"));
        }
        return apiId;
    }

    private void requireCode(List<Map<String, Object>> codes, String group, String code) {
        if (codes.stream().noneMatch(c -> group.equals(c.get("group")) && code.equals(c.get("code")))) {
            throw new BadInput("잘못된 값: " + code);
        }
    }

    private void protect(String pattern) {
        if (pattern.matches("/api/(admin|auth)(/.*)?")) throw new BadInput("관리·인증 API는 화면에서 바꿀 수 없습니다");
    }
}
