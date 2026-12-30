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

    public List<PostRow> list(int page, String category) {
        PostParam p = new PostParam();
        p.offset = Math.min(Math.max(page, 0), 10000) * 20;   // 음수, 과도한 값 차단
        p.categoryCd = category == null || category.isBlank() ? null : category;   // 없으면 전체
        return dao.selectList("post.list", p);
    }
    public PostRow one(long id) {
        PostRow row = dao.selectOne("post.one", param(id, null));
        if (row == null) throw notFound();
        return row;
    }
    public long create(PostController.Write body) {
        checkCategory(body.categoryCd(), 0);
        PostParam p = param(null, body);
        if (p.categoryCd == null) p.categoryCd = "GENERAL";   // post.sh처럼 지정하지 않는 호출
        dao.insert("post.insert", p);
        return p.postId;
    }
    public void update(long id, PostController.Write body) {
        checkCategory(body.categoryCd(), id);
        if (dao.update("post.update", param(id, body)) != 1) throw notFound();
        dao.updateNoScope("share.privatize", Map.of("id", id));   // 공개 불가 카테고리로 옮기면 비공개
    }
    public void delete(long id) {
        if (dao.update("post.delete", param(id, null)) != 1) throw notFound();
    }
    // 사용 중인 코드만 허용. 단, 이미 그 글에 저장된 코드는 미사용이 돼도 수정 가능
    private void checkCategory(String code, long postId) {
        if (code == null) return;
        Number n = dao.selectOneNoScope("apiadmin.categoryOk", Map.of("code", code, "postId", postId));
        if (n.intValue() == 0) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "사용할 수 없는 카테고리");
    }
    private PostParam param(Long id, PostController.Write body) {
        PostParam p = new PostParam();
        p.postId = id;
        if (body != null) {
            String title = Masker.mask(body.title());
            p.title = title.substring(0, Math.min(title.length(), 200));   // 마스킹 후 길이 초과 방지
            p.content = Masker.mask(body.content());
            p.categoryCd = body.categoryCd();
        }
        return p;
    }
    // 남의 글도 "없음"으로 응답: 존재 여부를 알려주지 않음
    private ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
}
