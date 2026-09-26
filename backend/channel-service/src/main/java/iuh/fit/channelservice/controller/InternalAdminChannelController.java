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

/**
 * Đường nội bộ cho workspace-service đọc tình trạng kênh của một tenant, phục vụ trang chi tiết
 * tenant ở khu vực quản trị. Đặt ngoài /api/v1 nên gateway không route tới; xác thực bằng
 * X-Internal-Secret ở InternalServiceAuthFilter.
 *
 * Chỉ đọc, không đổi trạng thái gì, nên không ghi audit ở đây — bên gọi mới biết actor là ai.
 */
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
                        view.getLastInboundError(),
                        // TelegramService ghi mốc này bằng getEpochSecond(), không phải millis.
                        view.getLastInboundErrorAt() == null
                                ? null
                                : Instant.ofEpochSecond(view.getLastInboundErrorAt())))
                .toList();

        return ResponseEntity.ok(channels);
    }
}
