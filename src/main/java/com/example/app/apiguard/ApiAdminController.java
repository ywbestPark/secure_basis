package com.example.app.apiguard;

import module java.base;
import com.example.app.data.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/admin/apis")
public class ApiAdminController {
    private final ApiAdminService service;
    private final ApiGuardService guard;
    private final ApiRegistry registry;
    private final TamperDetector tamper;
    public ApiAdminController(ApiAdminService service, ApiGuardService guard, ApiRegistry registry, TamperDetector tamper) {
        this.service = service; this.guard = guard; this.registry = registry; this.tamper = tamper;
    }

    @GetMapping("/options")
    public Map<String, Object> options() { return service.options(); }

    @GetMapping("/{id}")
    public Map<String, Object> find(@PathVariable long id) { return service.find(id); }

    @PostMapping
    public Map<String, Object> create(@RequestBody ApiAdminService.Form form) { return save(null, form); }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable long id, @RequestBody ApiAdminService.Form form) { return save(id, form); }

    private Map<String, Object> save(Long id, ApiAdminService.Form form) {
        long apiId = service.save(id, form);   // 여기서 커밋 완료
        registry.clear();                      // 커밋 뒤에 캐시를 비워야 새 값이 읽힘
        var result = guard.check(apiId);       // 저장 직후 자동 점검
        tamper.refresh();
        return Map.of("id", apiId, "status", result.status(), "messages", result.messages());
    }

    // 화면에 사유를 보여 주기 위해 400과 메시지를 돌려줌
    @ExceptionHandler(ApiAdminService.BadInput.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> bad(ApiAdminService.BadInput e) { return Map.of("message", e.getMessage()); }
}
