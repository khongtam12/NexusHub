package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.ZaloBotConnectionResponse;
import iuh.fit.channelservice.exception.ChannelNotFoundException;
import iuh.fit.channelservice.model.TenantChannel;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import iuh.fit.channelservice.service.ZaloBotService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/channels")
@RequiredArgsConstructor
public class ZaloBotChannelController {

    private static final String TENANT_HEADER = "X-Tenant-Id";

    private final ZaloBotService zaloBotService;
    private final TenantChannelRepository tenantChannelRepository;

    @GetMapping("/{id}/zalo-bot/connection")
    public ResponseEntity<ZaloBotConnectionResponse> getConnection(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id) {
        return ResponseEntity.ok(zaloBotService.describeConnection(requireOwnedZaloBotChannel(id, tenantId)));
    }

    @PostMapping("/{id}/zalo-bot/reconnect")
    public ResponseEntity<ZaloBotConnectionResponse> reconnect(
            @RequestHeader(TENANT_HEADER) String tenantId,
            @PathVariable String id) {
        TenantChannel channel = requireOwnedZaloBotChannel(id, tenantId);
        ZaloBotConnectionResponse status = zaloBotService.reconnect(channel);
        tenantChannelRepository.save(channel);
        return ResponseEntity.ok(status);
    }

    private TenantChannel requireOwnedZaloBotChannel(String id, String tenantId) {
        TenantChannel channel;
        try {
            channel = zaloBotService.requireZaloBotChannel(id);
        } catch (IllegalArgumentException ex) {
            throw new ChannelNotFoundException("Không tìm thấy kênh Zalo Bot với ID: " + id);
        }
        if (tenantId == null || tenantId.isBlank() || !tenantId.equals(channel.getTenantId())
                || channel.getDeletedAt() != null) {
            throw new ChannelNotFoundException("Không tìm thấy kênh Zalo Bot với ID: " + id);
        }
        return channel;
    }
}
