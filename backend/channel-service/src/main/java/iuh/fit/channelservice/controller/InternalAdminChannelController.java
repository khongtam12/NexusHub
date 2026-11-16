package iuh.fit.channelservice.controller;

import iuh.fit.channelservice.dto.response.InternalChannelDiagnosticsResponse;
import iuh.fit.channelservice.repository.TenantChannelRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/internal/admin/tenants")
@RequiredArgsConstructor
public class InternalAdminChannelController {

    private final TenantChannelRepository tenantChannelRepository;

    @GetMapping("/{tenantId}/channels")
    public ResponseEntity<List<InternalChannelDiagnosticsResponse>> channels(@PathVariable String tenantId) {
        List<InternalChannelDiagnosticsResponse> channels = tenantChannelRepository
                .findDiagnosticsByTenantId(tenantId)
                .stream()
                .map(view -> new InternalChannelDiagnosticsResponse(
                        view.getId(),
                        view.getChannelType(),
                        view.getDisplayName(),
                        Boolean.TRUE.equals(view.getActive()),
                        view.getDeletedAt(),
                        view.getLastInboundError() == null || view.getLastInboundError().isBlank() ? null
                                : "The channel could not process an incoming message. Check service logs for details.",
                        view.getLastInboundErrorAt() == null
                                ? null
                                : Instant.ofEpochSecond(view.getLastInboundErrorAt())))
                .toList();

        return ResponseEntity.ok(channels);
    }
}
