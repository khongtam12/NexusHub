package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.client.ChannelDiagnosticsClient;
import iuh.fit.workspaceservice.client.MailboxDiagnosticsClient;
import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.internal.MailboxDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantDiagnosticsResponse;
import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/**
 * Gộp tình trạng kết nối kênh của một tenant từ channel-service và notification-service.
 *
 * Tách khỏi AdminTenantService có chủ đích: service kia lo vòng đời tenant và đã được bốn test
 * @DataJpaTest dựng bằng tay, thêm hai FeignClient vào nó sẽ buộc cả bốn test phải khai báo
 * override dù không liên quan gì tới chẩn đoán. Đây cũng là một mối quan tâm khác hẳn — chỉ đọc,
 * không ghi audit, không đổi trạng thái.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AdminTenantDiagnosticsService {

    private final TenantRepository tenantRepository;
    private final ChannelDiagnosticsClient channelDiagnosticsClient;
    private final MailboxDiagnosticsClient mailboxDiagnosticsClient;

    /**
     * Hai nguồn gọi độc lập: nguồn nào hỏng thì chỉ nguồn đó bị đánh dấu unavailable, theo đúng
     * mẫu suy giảm mềm của AdminTenantService.getById với membership-service.
     */
    public AdminTenantDiagnosticsResponse diagnostics(String tenantId) {
        // Kiểm tenant tồn tại trước, để id bừa trả 404 thay vì 200 với hai danh sách rỗng.
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        List<ChannelDiagnosticsResponse> channels = List.of();
        boolean channelsUnavailable = false;
        try {
            List<ChannelDiagnosticsResponse> fetched = channelDiagnosticsClient.getChannels(tenantId);
            channels = fetched != null ? fetched : List.of();
        } catch (Exception e) {
            log.warn("Không lấy được tình trạng kênh của tenantId={} từ channel-service: {}",
                    tenantId, e.getMessage());
            channelsUnavailable = true;
        }

        List<MailboxDiagnosticsResponse> mailboxes = List.of();
        boolean mailboxesUnavailable = false;
        try {
            List<MailboxDiagnosticsResponse> fetched = mailboxDiagnosticsClient.getMailboxes(tenantId);
            mailboxes = fetched != null ? fetched : List.of();
        } catch (Exception e) {
            log.warn("Không lấy được tình trạng mailbox của tenantId={} từ notification-service: {}",
                    tenantId, e.getMessage());
            mailboxesUnavailable = true;
        }

        return new AdminTenantDiagnosticsResponse(channels, channelsUnavailable, mailboxes, mailboxesUnavailable);
    }
}
