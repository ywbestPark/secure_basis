package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import java.security.Principal;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin/security")
public class DetectController {
    public record RuleForm(int windowMin, int threshold, boolean use) {}
    private final CommonDao dao;
    public DetectController(CommonDao dao) { this.dao = dao; }

    @GetMapping("/events")
    public List<Map<String, Object>> events() { return dao.selectListNoScope("detect.events", Map.of()); }

    @GetMapping("/rules")
    public List<Map<String, Object>> rules() { return dao.selectListNoScope("detect.rules", Map.of()); }

    @PutMapping("/rules/{id}")
    public void save(@PathVariable String id, @RequestBody RuleForm f, Principal user) {
        // 0이면 모든 요청이 탐지되고, 너무 긴 시간은 조회 부담이 커짐
        if (f.windowMin() < 1 || f.windowMin() > 1440 || f.threshold() < 1 || f.threshold() > 100_000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        int n = dao.updateNoScope("detect.saveRule", Map.of("id", id, "windowMin", f.windowMin(),
                "threshold", f.threshold(), "useYn", f.use() ? "Y" : "N", "user", user.getName()));
        if (n == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
