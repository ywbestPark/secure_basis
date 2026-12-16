package com.example.app;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.app.apiguard.ApiAdminService;
import java.util.List;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

/** 거절되는 경우만 확인하므로 DB에 남는 것이 없음 */
@SpringBootTest
class ApiAdminTest {
    @Autowired ApiAdminService service;

    private void rejected(Long id, String pattern, String word) {
        var form = new ApiAdminService.Form("GET", pattern, "NONE", List.of(), List.of("ADMIN"));
        assertThatThrownBy(() -> service.save(id, form)).hasMessageContaining(word);
    }

    @Test @DisplayName("와일드카드 주소는 거절")
    void wildcard() {
        rejected(null, "/api/**", "형식");
        rejected(null, "/api/{x}/apis", "형식");
    }

    @Test @DisplayName("관리 API는 등록도 수정도 거절")
    void adminProtected() {
        rejected(null, "/api/admin/zz", "관리");
        rejected(20L, "/api/zz", "관리");
    }
}
