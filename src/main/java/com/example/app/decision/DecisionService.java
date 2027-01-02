package com.example.app.decision;

import module java.base;
import com.example.app.board.Masker;
import com.example.app.data.CommonDao;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class DecisionService {
    private final CommonDao dao;
    private final JsonMapper json;
    public DecisionService(CommonDao dao, JsonMapper json) { this.dao = dao; this.json = json; }

    public List<DecisionRow> list(int page) {
        DecisionParam p = new DecisionParam();
        p.offset = offset(page);
        return dao.selectList("decision.list", p);
    }
    public DecisionRow one(long id) { return found(dao.selectOne("decision.one", id(id))); }
    public long create(DecisionController.Write w) {
        DecisionParam p = param(null, w);
        dao.insert("decision.insert", p);
        return p.decisionId;
    }
    public void update(long id, DecisionController.Write w) {
        if (dao.update("decision.update", param(id, w)) != 1) throw notFound();
    }
    public void delete(long id) {
        if (dao.update("decision.delete", id(id)) != 1) throw notFound();
    }
    public List<DecisionRow> shared(int page) {
        return dao.selectListNoScope("share.decisionList", Map.of("offset", offset(page)));
    }
    public DecisionRow sharedOne(long id) {
        DecisionRow r = found(dao.selectOneNoScope("share.decisionOne", Map.of("id", id)));
        var d = json.readValue(r.body, DecisionController.Data.class);
        r.body = json.writeValueAsString(new DecisionController.Data(d.options(), d.factors(), d.memo(), d.risks(),
                "", "", "", "", "", "", List.of()));
        return r;
    }

    private DecisionParam param(Long id, DecisionController.Write w) {
        var d = w.data();
        if (d.factors().stream().anyMatch(f -> f.scores().size() != d.options().size()))
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "점수 개수가 선택지 수와 다름");
        var masked = new DecisionController.Data(
                d.options().stream().map(Masker::mask).toList(),
                d.factors().stream().map(f -> new DecisionController.Factor(Masker.mask(f.name()), f.weight(), f.scores())).toList(),
                d.memo() == null ? "" : Masker.mask(d.memo()),
                d.risks() == null ? List.of() : d.risks(),
                d.fail() == null ? "" : Masker.mask(d.fail()), d.action() == null ? "" : Masker.mask(d.action()),
                d.review() == null ? "" : d.review(),
                mask(d.chosen()), mask(d.expect()), mask(d.signal()),
                d.checks() == null ? List.of() : d.checks().stream().map(c -> new DecisionController.Check(c.date(), c.expected(),
                        c.changed(), c.signaled(), c.verdict(), mask(c.note()), mask(c.top()))).toList());   // 날짜는 마스킹 대상 아님
        DecisionParam p = id(id);
        String title = Masker.mask(w.title());
        p.title = title.substring(0, Math.min(title.length(), 200));   // 마스킹 후 길이 초과 방지
        p.body = json.writeValueAsString(masked);
        p.publicYn = w.open() ? "Y" : "N";   // 값이 없으면 false = 비공개
        return p;
    }
    private static String mask(String v) { return v == null ? "" : Masker.mask(v); }
    private static DecisionParam id(Long id) { DecisionParam p = new DecisionParam(); p.decisionId = id; return p; }
    private static int offset(int page) { return Math.min(Math.max(page, 0), 10000) * 20; }   // 과도한 값 차단
    private static DecisionRow found(DecisionRow r) { if (r == null) throw notFound(); return r; }
    // 남의 것도 "없음"으로 응답: 존재 여부를 알려주지 않음
    private static ResponseStatusException notFound() { return new ResponseStatusException(HttpStatus.NOT_FOUND); }
}
