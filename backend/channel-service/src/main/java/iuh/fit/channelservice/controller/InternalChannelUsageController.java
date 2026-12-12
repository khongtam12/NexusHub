package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/channels/internal/tenants")
@RequiredArgsConstructor
public class InternalChannelUsageController {
    private final TenantChannelRepository tenantChannelRepository;

    @GetMapping("/{tenantId}/usage")
    public ResponseEntity<Map<String, Long>> usage(@PathVariable String tenantId) {
        long connectedChannels = tenantChannelRepository.countByTenantIdAndDeletedAtIsNull(tenantId);
        return ResponseEntity.ok(Map.of("connectedChannels", Math.max(0L, connectedChannels)));
    }
}
