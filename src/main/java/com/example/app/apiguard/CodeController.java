package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** 공통코드 관리. 접근 권한(ADMIN)은 SEC_API/SEC_ROLE_API로 통제, 캐시 없이 즉시 반영 */
@RestController
@RequestMapping("/api/admin/codes")
public class CodeController {
    public record Code(
            @NotNull @Pattern(regexp = "[A-Za-z0-9_]{1,30}") String code,   // COM_CODE.CODE 30자, URL에 안전한 문자만
            @NotBlank @Size(max = 50) String name,                         // CODE_NM 50 CHAR
            @Min(0) @Max(9999) int sortNo,
            @NotNull @Pattern(regexp = "[YN]") String useYn,               // 삭제 대신 미사용 처리(참조 보존)
            @Size(max = 100) String attr1) {}                              // ATTR1 100 CHAR
    private final CommonDao dao;
    public CodeController(CommonDao dao) { this.dao = dao; }

    @GetMapping
    public Map<String, Object> list() {
        return Map.of("groups", dao.selectListNoScope("apiadmin.codeGroups", Map.of()),
                      "codes", dao.selectListNoScope("apiadmin.codeAll", Map.of()));
    }
    @PostMapping("/{group}") @ResponseStatus(HttpStatus.CREATED)
    public void create(@PathVariable String group, @Valid @RequestBody Code body) {
        editable(group);
        try { dao.updateNoScope("apiadmin.codeInsert", param(group, body.code(), body)); }
        catch (DuplicateKeyException e) { throw new ResponseStatusException(HttpStatus.CONFLICT); }
    }
    @PutMapping("/{group}/{code}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable String group, @PathVariable String code, @Valid @RequestBody Code body) {
        editable(group);
        // 코드값은 주소의 것만 사용(본문의 code로 바꿀 수 없음)
        if (dao.updateNoScope("apiadmin.codeUpdate", param(group, code, body)) != 1)
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
    private void editable(String group) {
        String sys = dao.selectOneNoScope("apiadmin.codeSys", Map.of("group", group));
        if (sys == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (!"N".equals(sys)) throw new ResponseStatusException(HttpStatus.FORBIDDEN);   // 보안 로직 의존 코드
    }
    private Map<String, Object> param(String group, String code, Code b) {
        Map<String, Object> p = new HashMap<>();   // attr1이 null일 수 있어 Map.of 사용 불가
        p.put("group", group); p.put("code", code); p.put("name", b.name().strip());
        p.put("sortNo", b.sortNo()); p.put("useYn", b.useYn()); p.put("attr1", b.attr1());
        return p;
    }
}
