package com.example.app.board;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** 공개 글 읽기(로그인한 회원)와 공개 설정(ADMIN). 접근 권한은 SEC_ROLE_API로 관리 */
@RestController
@RequestMapping("/api")
public class ShareController {
    public record Open(boolean open) {}
    private final CommonDao dao;
    public ShareController(CommonDao dao) { this.dao = dao; }

    @GetMapping("/categories")
    public List<Map<String, Object>> categories() { return dao.selectListNoScope("apiadmin.categories", Map.of()); }

    @GetMapping("/shared/posts")
    public List<PostRow> list(@RequestParam(defaultValue = "0") int page,
                              @RequestParam(defaultValue = "") String category) {
        return dao.selectListNoScope("share.list", Map.of("offset", Math.min(Math.max(page, 0), 10000) * 20, "category", category));
    }
    @GetMapping("/shared/posts/{id}")
    public PostRow one(@PathVariable long id) {
        PostRow row = dao.selectOneNoScope("share.one", Map.of("id", id));
        if (row == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return row;
    }
    /** 본인 글이 아니면 빈 값: 화면에서 버튼을 숨김 */
    @GetMapping("/admin/posts/{id}/public")
    public Map<String, String> state(@PathVariable long id, Authentication auth) {
        String yn = dao.selectOneNoScope("share.state", Map.of("id", id, "userId", auth.getName()));
        return Map.of("publicYn", yn == null ? "" : yn);
    }
    @PutMapping("/admin/posts/{id}/public") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void set(@PathVariable long id, @RequestBody Open body, Authentication auth) {
        int n = dao.updateNoScope("share.setState",
                Map.of("id", id, "userId", auth.getName(), "publicYn", body.open() ? "Y" : "N"));
        if (n != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }
}
