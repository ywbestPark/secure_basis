package com.example.app.board;

import module java.base;
import com.example.app.data.CommonDao;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/posts")
public class PostController {
    public record Write(@NotBlank @Size(max = 200) String title, @NotBlank @Size(max = 100000) String content, @Size(max = 30) String categoryCd) {}
    private final PostService service;
    public PostController(PostService service) { this.service = service; }

    @GetMapping
    public List<PostRow> list(@RequestParam(defaultValue = "0") int page,
                              @RequestParam(required = false) String category) { return service.list(page, category); }
    @GetMapping("/{id}")
    public PostRow one(@PathVariable long id) { return service.one(id); }
    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Long> create(@Valid @RequestBody Write body) { return Map.of("postId", service.create(body)); }
    @PutMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@PathVariable long id, @Valid @RequestBody Write body) { service.update(id, body); }
    @DeleteMapping("/{id}") @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable long id) { service.delete(id); }
}
