package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.MailboxDiagnosticsResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * Đọc tình trạng mailbox đã kết nối của một tenant từ notification-service, cho trang chi tiết
 * tenant ở khu vực quản trị. Dùng InternalAuthFeignConfig để đính X-Internal-Secret.
 */
@FeignClient(
        name = "notification-service-internal-diagnostics",
        url = "${notification.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface MailboxDiagnosticsClient {

    @GetMapping("/internal/admin/tenants/{tenantId}/mailboxes")
    List<MailboxDiagnosticsResponse> getMailboxes(@PathVariable("tenantId") String tenantId);
}
