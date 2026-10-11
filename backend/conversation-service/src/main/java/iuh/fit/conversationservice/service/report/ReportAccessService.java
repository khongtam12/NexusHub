package iuh.fit.conversationservice.service.report;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.client.MembershipClient;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class ReportAccessService {

    static final String VIEW_REPORTS = "reports:access";
    static final String EXPORT_CSV = "reports:export_csv";
    private static final String REPORTS_MODULE = "reports";

    private final MembershipClient membershipClient;
    private final ObjectMapper objectMapper;

    public ReportViewer requireReports(String tenantId, String userId) {
        ReportViewer viewer = resolve(tenantId, userId);
        if (!viewer.canViewReports()) {
            throw denied();
        }
        return viewer;
    }

    public ReportViewer requireCsvExport(String tenantId, String userId) {
        ReportViewer viewer = resolve(tenantId, userId);
        if (!viewer.canExportCsv()) {
            throw denied();
        }
        return viewer;
    }

    public ReportViewer resolve(String tenantId, String userId) {
        if (isBlank(tenantId) || isBlank(userId)) {
            throw denied();
        }

        Map<String, Object> member;
        String permissionsJson;
        try {
            member = membershipClient.getMemberDetail(tenantId, userId);
            permissionsJson = membershipClient.getMemberPermissionsJson(tenantId, userId);
        } catch (Exception e) {
            log.error("Failed to resolve report access for tenantId={}, userId={}", tenantId, userId, e);
            throw denied();
        }

        Object memberId = member != null ? member.get("id") : null;
        if (!(memberId instanceof String id) || id.isBlank()) {
            throw denied();
        }

        String role = member.get("role") instanceof String r ? r.toUpperCase() : "";
        JsonNode permissions = parse(permissionsJson);
        boolean canView = allows(role, permissions, VIEW_REPORTS);
        boolean canExport = canView && allows(role, permissions, EXPORT_CSV);
        return new ReportViewer(id, canView, canExport);
    }

    static boolean allows(String role, JsonNode permissions, String key) {
        if ("OWNER".equals(role)) {
            return true;
        }

        JsonNode module = permissions.get(REPORTS_MODULE);
        if (module == null || module.isNull()) {
            return "ADMIN".equals(role);
        }

        String access = module.path("access").asText("").toUpperCase();
        if ("ALL".equals(access) || "FULL".equals(access)) {
            return true;
        }
        if ("SOME".equals(access)) {
            for (JsonNode granted : module.path("granted")) {
                if (key.equals(granted.asText())) {
                    return true;
                }
            }
        }
        return false;
    }

    private JsonNode parse(String permissionsJson) {
        if (isBlank(permissionsJson)) {
            return objectMapper.createObjectNode();
        }
        try {
            JsonNode node = objectMapper.readTree(permissionsJson);
            return node != null && node.isObject() ? node : objectMapper.createObjectNode();
        } catch (Exception e) {
            log.warn("Could not parse member permissions JSON: {}", e.getMessage());
            return objectMapper.createObjectNode();
        }
    }

    private static AppException denied() {
        return new AppException(ErrorCode.REPORT_ACCESS_DENIED);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
