package iuh.fit.workspaceservice.security;

import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.dto.internal.AuditLogRequest;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Ghi audit log cho thao tác admin trên tenant, qua identity-service (không có bảng audit log
 * riêng ở workspace-service — xem AdminAuditClient). Phải gọi TRƯỚC khi service nghiệp vụ
 * commit, và nếu ghi audit lỗi thì phải rollback toàn bộ thao tác — vì vậy lỗi ở đây được ném
 * lại thành unchecked exception (không catch-and-continue), để @Transactional của service gọi
 * nó cuộn lại đúng cách.
 */
@Service
@RequiredArgsConstructor
public class AdminAuditRecorder {

    private static final int MAX_USER_AGENT_LENGTH = 255;

    private final AdminAuditClient auditClient;

    public void record(AdminActor actor, TenantAdminAction action, String targetId,
            String valueBefore, String valueAfter, String reason) {
        HttpServletRequest request = currentRequest();
        try {
            auditClient.recordAuditLog(new AuditLogRequest(
                    actor.userId(),
                    actor.email(),
                    actor.systemRole(),
                    action,
                    "TENANT",
                    targetId,
                    valueBefore,
                    valueAfter,
                    reason,
                    "SUCCESS",
                    request == null ? null : clientIp(request),
                    request == null ? null : truncate(request.getHeader("User-Agent"))));
        } catch (Exception e) {
            throw new IllegalStateException(
                    "Ghi audit log thất bại, huỷ toàn bộ thao tác trên tenant " + targetId + ": " + e.getMessage(), e);
        }
    }

    private HttpServletRequest currentRequest() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            return attributes.getRequest();
        }
        return null;
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            return forwarded.split(",")[0].trim();
        }
        return request.getRemoteAddr();
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_USER_AGENT_LENGTH ? value : value.substring(0, MAX_USER_AGENT_LENGTH);
    }
}
