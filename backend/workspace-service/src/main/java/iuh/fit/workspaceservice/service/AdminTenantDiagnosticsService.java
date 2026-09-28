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

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminTenantDiagnosticsService {

    private final TenantRepository tenantRepository;
    private final ChannelDiagnosticsClient channelDiagnosticsClient;
    private final MailboxDiagnosticsClient mailboxDiagnosticsClient;

    public AdminTenantDiagnosticsResponse diagnostics(String tenantId) {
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
