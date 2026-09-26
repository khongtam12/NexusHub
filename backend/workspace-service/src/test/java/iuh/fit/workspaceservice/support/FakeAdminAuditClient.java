package iuh.fit.workspaceservice.support;

import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.dto.internal.AuditLogRequest;

/**
 * Fake tay cho AdminAuditClient — dùng ở mọi test cần AdminAuditRecorder nhưng chạy trên
 * @DataJpaTest (không có hạ tầng Feign). Xem AdminTenantSearchTest cho lý do không dùng Mockito.
 */
public class FakeAdminAuditClient implements AdminAuditClient {

    public volatile boolean throwOnCall = false;
    public volatile AuditLogRequest lastRequest;

    @Override
    public void recordAuditLog(AuditLogRequest request) {
        if (throwOnCall) {
            throw new RuntimeException("identity-service unreachable");
        }
        lastRequest = request;
    }
}
