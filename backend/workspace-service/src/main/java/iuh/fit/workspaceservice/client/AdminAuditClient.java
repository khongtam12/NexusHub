package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.AuditLogRequest;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(
        name = "identity-service-internal-audit",
        url = "${identity.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface AdminAuditClient {

    @PostMapping("/internal/admin/audit-logs")
    void recordAuditLog(@RequestBody AuditLogRequest request);
}
