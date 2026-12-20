package com.example.app.apiguard;

import module java.base;
import com.example.app.data.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/apis")
public class AdminApiController {
    private final CommonDao dao;
    private final ApiGuardService guard;
    private final TamperDetector tamper;
    public AdminApiController(CommonDao dao, ApiGuardService guard, TamperDetector tamper) {
        this.dao = dao; this.guard = guard; this.tamper = tamper;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = dao.selectListNoScope("apiguard.list", Map.of());
        // 설명(목적)은 별도 테이블(SEC_API_DESC)에 있어 목록에 합쳐서 내려줌. 점검 쿼리(apiguard.list)는 그대로 둠
        List<Map<String, Object>> ds = dao.selectListNoScope("apiadmin.descriptions", Map.of());
        Map<Long, String> desc = new HashMap<>();
        for (Map<String, Object> d : ds) desc.put(((Number) d.get("id")).longValue(), String.valueOf(d.get("description")));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> row = new LinkedHashMap<>(r);
            String text = desc.get(((Number) r.get("id")).longValue());
            if (text != null) row.put("description", text);
            out.add(row);
        }
        return out;
    }

    @PostMapping("/{id}/check")
    public ApiGuardService.Result check(@PathVariable long id) {
        try {
            ApiGuardService.Result r = guard.check(id);
            tamper.refresh();
            return r;
        } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
    }
}
