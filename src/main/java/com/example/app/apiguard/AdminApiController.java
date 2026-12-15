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
    public List<Map<String, Object>> list() { return dao.selectListNoScope("apiguard.list", Map.of()); }

    @PostMapping("/{id}/check")
    public ApiGuardService.Result check(@PathVariable long id) {
        try {
            ApiGuardService.Result r = guard.check(id);
            tamper.refresh();
            return r;
        } catch (IllegalArgumentException e) { throw new ResponseStatusException(HttpStatus.NOT_FOUND); }
    }
}
