package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.AuditLogRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Gọi POST /internal/admin/audit-logs ở identity-service — workspace-service không có bảng
 * audit log riêng, mọi vết admin phải tập trung một chỗ (tránh phân mảnh audit log xuyên
 * service). Dùng qua AdminAuditRecorder, không gọi trực tiếp từ service nghiệp vụ.
 */
@FeignClient(
        name = "identity-service-internal-audit",
        url = "${identity.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface AdminAuditClient {

    @PostMapping("/internal/admin/audit-logs")
    void recordAuditLog(@RequestBody AuditLogRequest request);
}
