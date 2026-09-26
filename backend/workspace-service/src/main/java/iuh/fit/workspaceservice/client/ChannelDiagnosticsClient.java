package iuh.fit.workspaceservice.client;

import iuh.fit.workspaceservice.config.InternalAuthFeignConfig;
import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

/**
 * Đọc tình trạng kênh của một tenant từ channel-service, cho trang chi tiết tenant ở khu vực
 * quản trị. Dùng InternalAuthFeignConfig để đính X-Internal-Secret giống AdminActorClient.
 */
@FeignClient(
        name = "channel-service-internal-diagnostics",
        url = "${channel.service.base-url}",
        configuration = InternalAuthFeignConfig.class)
public interface ChannelDiagnosticsClient {

    @GetMapping("/internal/admin/tenants/{tenantId}/channels")
    List<ChannelDiagnosticsResponse> getChannels(@PathVariable("tenantId") String tenantId);
}
