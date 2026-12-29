package com.example.app.apiguard;

import module java.base;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/** 붙여넣은 자바 소스를 Opengrep 으로 점검. ADMIN 전용. 소스는 컴파일·실행·저장·로그 기록하지 않음 */
@RestController
@RequestMapping("/api/admin/cwe")
public class CweController {
    public record Form(String code) {}
    public record Item(int line, String cwe, String message) {}
    static class Bad extends RuntimeException { Bad(String m) { super(m); } }

    private static final String TOOLS = "/home/opc/tools";
    private static final int MAX_BYTES = 100 * 1024;   // 요청 크기와 점검 시간 제한
    private static final int TIMEOUT_SEC = 60;         // 멈춘 점검이 메모리를 계속 잡지 않게
    private final Semaphore one = new Semaphore(1);    // 메모리 948MB 서버: 동시에 1건만
    private final ObjectMapper json = new ObjectMapper();

    @PostMapping
    public Map<String, Object> check(@RequestBody Form form) throws Exception {
        String code = form.code();
        if (code == null || code.isBlank()) throw new Bad("자바 코드를 붙여넣으세요");
        if (code.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) throw new Bad("100KB까지 점검할 수 있습니다");
        if (!one.tryAcquire()) throw new Bad("다른 점검이 진행 중입니다. 잠시 뒤 다시 누르세요");
        Path dir = null;
        try {
            dir = Files.createTempDirectory("cwe-");   // 소유자(opc)만 읽을 수 있는 임시 폴더
            Files.writeString(dir.resolve("Snippet.java"), code);
            Path out = dir.resolve("out.json");
            // oom_score_adj 1000: 메모리가 부족하면 앱보다 점검이 먼저 종료됨
            // 사용자 입력은 명령줄에 넣지 않음(명령 삽입 방지)
            ProcessBuilder pb = new ProcessBuilder("/bin/sh", "-c", "echo 1000 > /proc/self/oom_score_adj; exec \"$@\"", "sh",
                    TOOLS + "/opengrep/opengrep", "scan", "-f", TOOLS + "/semgrep-rules/java",
                    "-f", "/home/opc/git/secure_basis/cwe/project-rules.yml", "--json", "-j", "1", "Snippet.java");
            // 앱의 환경 변수(DB 비밀번호, JWT_SECRET)를 외부 프로그램에 넘기지 않음
            pb.environment().clear();
            pb.environment().putAll(Map.of("HOME", "/home/opc", "PATH", "/usr/bin:/bin", "LANG", "en_US.UTF-8"));
            pb.directory(dir.toFile()).redirectOutput(out.toFile()).redirectError(ProcessBuilder.Redirect.DISCARD);
            Process p = pb.start();
            if (!p.waitFor(TIMEOUT_SEC, TimeUnit.SECONDS)) {
                p.descendants().forEach(ProcessHandle::destroyForcibly);
                p.destroyForcibly();
                throw new Bad("점검 시간이 초과됐습니다");
            }
            if (p.exitValue() != 0) throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR, "scan exit " + p.exitValue());
            JsonNode root = json.readTree(Files.readString(out));
            // 같은 줄·같은 CWE 는 한 건으로 묶음
            Map<String, Item> found = new LinkedHashMap<>();
            for (JsonNode r : root.path("results")) {
                JsonNode extra = r.path("extra");
                JsonNode c = extra.path("metadata").path("cwe");
                String raw = c.isArray() ? c.path(0).asString("") : c.asString("");
                String cwe = raw.isEmpty() ? "CWE 미분류" : raw.split(":")[0].strip();
                int line = r.path("start").path("line").asInt(0);
                found.putIfAbsent(line + " " + cwe, new Item(line, cwe, extra.path("message").asString("")));
            }
            List<Item> items = found.values().stream().sorted(Comparator.comparingInt(Item::line)).toList();
            // errors 가 있으면 일부를 해석하지 못한 것: 화면에서 경고
            return Map.of("items", items, "incomplete", !root.path("errors").isEmpty());
        } finally {
            one.release();
            if (dir != null) {   // 붙여넣은 소스를 바로 삭제
                try (var walk = Files.walk(dir)) {
                    walk.sorted(Comparator.reverseOrder()).forEach(f -> f.toFile().delete());
                }
            }
        }
    }

    @ExceptionHandler(Bad.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> bad(Bad e) { return Map.of("message", e.getMessage()); }
}
