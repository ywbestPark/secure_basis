package com.example.app.security;

import module java.base;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/** 가입은 누구나, /api/admin/** 는 SEC_ROLE_API에 따라 ADMIN만 */
@RestController
@RequestMapping("/api")
public class MemberController {
    public record Signup(String userId, String password) {}
    public record Change(String status, String role) {}
    public record Password(String current, String next) {}
    private final MemberService members;
    public MemberController(MemberService members) { this.members = members; }

    @PostMapping("/auth/signup") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signup(@RequestBody Signup b) { members.register(b.userId(), b.password()); }

    @PostMapping("/auth/password") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void password(@RequestBody Password b, Authentication auth) {
        members.changePassword(auth.getName(), b.current(), b.next());
    }

    @GetMapping("/admin/members")
    public List<Map<String, Object>> list() { return members.list(); }

    @PutMapping("/admin/members/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable String id, @RequestBody Change b, Authentication auth) {
        members.change(auth.getName(), id, b.status(), b.role());
    }

    @DeleteMapping("/admin/members/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reject(@PathVariable String id, Authentication auth) { members.reject(auth.getName(), id); }

    @PostMapping("/admin/members/{id}/password")
    public Map<String, String> reset(@PathVariable String id, Authentication auth) {
        return Map.of("password", members.resetPassword(auth.getName(), id));
    }

    @ExceptionHandler(MemberService.Rejected.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> rejected(MemberService.Rejected e) { return Map.of("message", e.getMessage()); }
}
