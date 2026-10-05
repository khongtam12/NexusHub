package iuh.fit.workspaceservice.support;

import iuh.fit.workspaceservice.client.ChannelDiagnosticsClient;
import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;

import java.util.List;

/**
 * Fake tay cho ChannelDiagnosticsClient. Có cờ throwOnCall để cùng một test class vừa kiểm được
 * đường suy giảm mềm (channel-service chết) vừa kiểm được đường thành công — xem
 * FakeAdminAuditClient cho lý do không dùng Mockito.
 */
public class FakeChannelDiagnosticsClient implements ChannelDiagnosticsClient {

    public volatile boolean throwOnCall = false;
    public volatile List<ChannelDiagnosticsResponse> channels = List.of();
    public volatile String lastTenantId;

    @Override
    public List<ChannelDiagnosticsResponse> getChannels(String tenantId) {
        lastTenantId = tenantId;
        if (throwOnCall) {
            throw new RuntimeException("channel-service unreachable");
        }
        return channels;
    }
}
