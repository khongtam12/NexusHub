package iuh.fit.notificationservice.controller;

import iuh.fit.notificationservice.dto.response.InternalMailboxDiagnosticsResponse;
import iuh.fit.notificationservice.repository.MailboxConnectionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Đường nội bộ cho workspace-service đọc tình trạng mailbox của một tenant, phục vụ trang chi
 * tiết tenant ở khu vực quản trị. Đặt ngoài /api/v1 nên gateway không route tới; xác thực bằng
 * X-Internal-Secret ở InternalServiceAuthFilter.
 *
 * Chỉ đọc. Việc lọc trường bí mật nằm ở bước map sang DTO dưới đây — không trả entity thẳng ra.
 */
@RestController
@RequestMapping("/internal/admin/tenants")
@RequiredArgsConstructor
public class InternalAdminMailboxController {

    private final MailboxConnectionRepository mailboxConnectionRepository;

    @GetMapping("/{tenantId}/mailboxes")
    public ResponseEntity<List<InternalMailboxDiagnosticsResponse>> mailboxes(@PathVariable String tenantId) {
        List<InternalMailboxDiagnosticsResponse> mailboxes = mailboxConnectionRepository
                .findByTenantId(tenantId)
                .stream()
                .map(mailbox -> new InternalMailboxDiagnosticsResponse(
                        mailbox.getId(),
                        mailbox.getProvider(),
                        mailbox.getMailboxEmail(),
                        mailbox.getDisplayName(),
                        mailbox.getStatus(),
                        mailbox.getTokenExpiresAt(),
                        mailbox.getInboundProvider(),
                        mailbox.getOutboundProvider(),
                        mailbox.getChannelId(),
                        mailbox.getChannelActive(),
                        mailbox.getImapHost(),
                        mailbox.getImapPort(),
                        mailbox.getSmtpHost(),
                        mailbox.getSmtpPort(),
                        mailbox.getCreatedAt(),
                        mailbox.getUpdatedAt()))
                .toList();

        return ResponseEntity.ok(mailboxes);
    }
}
