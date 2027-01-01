package com.example.app.apiguard;

import module java.base;
import com.example.app.data.CommonDao;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/** 다국어. /api/i18n 은 로그인 전에도 읽기 가능(GET), /api/admin/i18n 은 SEC_ROLE_API로 ADMIN만 */
@RestController
@RequestMapping("/api")
public class I18nController {
    // ko, en, zh_CN 형태만 허용
    private static final Pattern LANG = Pattern.compile("[a-z]{2,3}(_[A-Z]{2})?");
    // 화면 코드의 키(예: board.new, code.BOARD_CATE.KNOW)
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.\\-]{1,100}");
    private static final int MAX_ITEMS = 1000;  // 한 번의 일괄 등록 건수: 화면 전체 문구보다 넉넉하고 과도한 요청은 차단
    private static final int MAX_TEXT = 1000;   // I18N_MSG.MSG_TEXT 길이

    public static class Bad extends RuntimeException { Bad(String m) { super(m); } }

    private final CommonDao dao;
    public I18nController(CommonDao dao) { this.dao = dao; }

    /** 사용 중인 언어 목록(언어 선택용) */
    @GetMapping("/i18n")
    public List<Map<String, Object>> languages() { return dao.selectListNoScope("apiadmin.i18nLangs", Map.of()); }

    /** 한 언어의 번역. 사용 중지한 언어는 404. DB에 번역이 없으면 빈 객체(화면은 파일 사전을 씀) */
    @GetMapping("/i18n/{lang}")
    public Map<String, String> texts(@PathVariable String lang) {
        require(lang, "apiadmin.i18nLangOn");
        List<Map<String, Object>> rows = dao.selectListNoScope("apiadmin.i18nTexts", Map.of("lang", lang));
        Map<String, String> out = new LinkedHashMap<>();
        rows.forEach(r -> out.put((String) r.get("key"), (String) r.get("text")));
        return out;
    }

    /** 관리 조회. 사용 중지 언어도 가능: 번역을 다 채운 뒤 켤 수 있게 */
    @GetMapping("/admin/i18n")
    public List<Map<String, Object>> list(@RequestParam String lang) {
        require(lang, "apiadmin.i18nLangAny");
        return dao.selectListNoScope("apiadmin.i18nAdmin", Map.of("lang", lang));
    }

    /** 일괄 저장 {키: 번역}. 빈 번역은 삭제. 하나라도 잘못되면 아무것도 저장하지 않음 */
    @PutMapping("/admin/i18n/{lang}")
    @Transactional
    public Map<String, Integer> save(@PathVariable String lang, @RequestBody Map<String, String> body,
                                     Authentication auth) {
        require(lang, "apiadmin.i18nLangAny");
        if (body.isEmpty() || body.size() > MAX_ITEMS) throw new Bad("번역은 1~" + MAX_ITEMS + "건씩 저장합니다.");
        body.forEach((key, text) -> {
            if (!KEY.matcher(key).matches()) throw new Bad("키 형식이 올바르지 않습니다.");
            if (text == null || text.length() > MAX_TEXT) throw new Bad(key + ": 번역은 " + MAX_TEXT + "자까지입니다.");
        });
        int saved = 0, deleted = 0;
        for (var e : body.entrySet()) {
            // 줄바꿈만 남기고 제어 문자는 제거
            String text = e.getValue().replaceAll("[\\p{Cntrl}&&[^\\n]]", "").strip();
            Map<String, Object> p = new HashMap<>();
            p.put("lang", lang); p.put("key", e.getKey()); p.put("text", text); p.put("user", auth.getName());
            if (text.isEmpty()) deleted += dao.updateNoScope("apiadmin.i18nDelete", p);
            else { dao.updateNoScope("apiadmin.i18nSave", p); saved++; }
        }
        return Map.of("saved", saved, "deleted", deleted);
    }

    private void require(String lang, String query) {
        if (!LANG.matcher(lang).matches()) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        Number n = dao.selectOneNoScope(query, Map.of("lang", lang));
        if (n.intValue() == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
    }

    @ExceptionHandler(Bad.class) @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> bad(Bad e) { return Map.of("message", e.getMessage()); }
}
