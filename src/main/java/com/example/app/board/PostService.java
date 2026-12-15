package com.example.app.board;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PostService {
    private final CommonDao dao;
    public PostService(CommonDao dao) { this.dao = dao; }

    public List<PostRow> list(int page) {
        PostParam p = new PostParam();
        p.offset = Math.min(Math.max(page, 0), 10000) * 20;   // 음수, 과도한 값 차단
        return dao.selectList("post.list", p);
    }
    public PostRow one(long id) {
        PostRow row = dao.selectOne("post.one", param(id, null));
        if (row == null) throw notFound();
        return row;
    }
    public long create(PostController.Write body) {
        PostParam p = param(null, body);
        dao.insert("post.insert", p);
        return p.postId;
    }
    public void update(long id, PostController.Write body) {
        if (dao.update("post.update", param(id, body)) != 1) throw notFound();
    }
    public void delete(long id) {
        if (dao.update("post.delete", param(id, null)) != 1) throw notFound();
    }
    private PostParam param(Long id, PostController.Write body) {
        PostParam p = new PostParam();
        p.postId = id;
        if (body != null) {
            String title = Masker.mask(body.title());
            p.title = title.substring(0, Math.min(title.length(), 200));   // 마스킹 후 길이 초과 방지
            p.content = Masker.mask(body.content());
        }
        return p;
    }
    // 남의 글도 "없음"으로 응답: 존재 여부를 알려주지 않음
    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
}
