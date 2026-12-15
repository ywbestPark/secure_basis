package com.example.app.security;

import module java.base;
import com.example.app.data.CommonDao;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;

@Service
public class ApiPermissionService {
    private final CommonDao dao;
    public ApiPermissionService(CommonDao dao) { this.dao = dao; }

    /** 허용되면 API 번호, 아니면 null. 등록이 없거나 데이터 접근 API의 상태가 VALID가 아니면 거부 */
    public Long authorize(Collection<? extends GrantedAuthority> auth, String method, String path, HttpServletRequest req) {
        if (auth.isEmpty()) return null;
        List<Map<String, Object>> rows = dao.selectListNoScope("auth.findApiMatches", Map.of(
                "method", method, "roles", auth.stream().map(GrantedAuthority::getAuthority).toList()));
        PathContainer target = PathContainer.parsePath(path);
        PathPattern best = null;
        Map<String, Object> bestRow = null;
        for (Map<String, Object> row : rows) {
            PathPattern p = PathPatternParser.defaultInstance.parse((String) row.get("pattern"));
            // 여러 패턴이 맞으면 가장 구체적인 것을 선택
            if (p.matches(target) && (best == null || PathPattern.SPECIFICITY_COMPARATOR.compare(p, best) < 0)) {
                best = p; bestRow = row;
            }
        }
        if (bestRow == null) return null;
        if ("SCOPED".equals(bestRow.get("accessType")) && !"VALID".equals(bestRow.get("status"))) {
            AuditNote.add(req, "API_STATUS:" + bestRow.get("status"));
            return null;
        }
        return ((Number) bestRow.get("id")).longValue();
    }
}
