package com.example.app.decision;

import module java.base;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class DecisionController {
    // 선택지 2~5: 휴대폰 한 화면에서 비교 가능한 수. 점수·중요도 1~10: 책의 방식
    public record Factor(@NotBlank @Size(max = 50) String name, @Min(1) @Max(10) int weight,
                         @NotNull @Size(min = 2, max = 5) List<@NotNull @Min(1) @Max(10) Integer> scores) {}
    public record Check(@Pattern(regexp = "[0-9]{4}-[0-9]{2}-[0-9]{2}") String date,
                        @Pattern(regexp = "y|n") String expected, @Pattern(regexp = "y|n") String changed, @Pattern(regexp = "y|n") String signaled,
                        @Pattern(regexp = "keep|adjust|redo") String verdict, @Size(max = 500) String note, @Size(max = 80) String top) {}
    public record Data(@NotNull @Size(min = 2, max = 5) List<@NotBlank @Size(max = 50) String> options,
                       @NotNull @Size(min = 3, max = 10) List<@NotNull @Valid Factor> factors,   // 3개 미만은 비교 의미가 약함
                       @Size(max = 1000) String memo,
                       @Size(max = 5) List<@Pattern(regexp = "ok|no|") String> risks,
                       @Size(max = 500) String fail, @Size(max = 500) String action,
                       @Pattern(regexp = "([0-9]{4}-[0-9]{2}-[0-9]{2})?") String review,
                       @Size(max = 100) String chosen, @Size(max = 500) String expect, @Size(max = 500) String signal,
                       @Size(max = 50) List<@NotNull @Valid Check> checks) {}                                        // 최악의 경우 메모
    public record Write(@NotBlank @Size(max = 200) String title, boolean open, @NotNull @Valid Data data) {}

    private final DecisionService service;
    public DecisionController(DecisionService service) { this.service = service; }

    @GetMapping("/decisions")
    public List<DecisionRow> list(@RequestParam(defaultValue = "0") int page) { return service.list(page); }
    @GetMapping("/decisions/{id}")
    public DecisionRow one(@PathVariable long id) { return service.one(id); }
    @PostMapping("/decisions") @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create(@Valid @RequestBody Write body) { return Map.of("decisionId", service.create(body)); }
    @PutMapping("/decisions/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable long id, @Valid @RequestBody Write body) { service.update(id, body); }
    @DeleteMapping("/decisions/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) { service.delete(id); }
    @GetMapping("/shared/decisions")
    public List<DecisionRow> shared(@RequestParam(defaultValue = "0") int page) { return service.shared(page); }
    @GetMapping("/shared/decisions/{id}")
    public DecisionRow sharedOne(@PathVariable long id) { return service.sharedOne(id); }
}
