package iuh.fit.channelservice.service;

import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.channelservice.exception.PlanEntitlementException;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class PlanEntitlementGuardTest {
    private final WorkspaceClient workspaceClient = mock(WorkspaceClient.class);
    private final PlanEntitlementGuard guard = new PlanEntitlementGuard(workspaceClient);

    @Test
    void allowsChannelBelowQuota() {
        when(workspaceClient.getEntitlements("tenant-1")).thenReturn(response(3L));
        assertThatCode(() -> guard.requireQuotaCapacity("tenant-1", "MAX_CHANNELS", 2L))
                .doesNotThrowAnyException();
        assertThatCode(() -> guard.requireQuotaCapacity("tenant-1", "MAX_CHANNELS", 1L))
                .doesNotThrowAnyException();
        verify(workspaceClient, times(1)).getEntitlements("tenant-1");
    }

    @Test
    void rejectsChannelAtQuota() {
        when(workspaceClient.getEntitlements("tenant-1")).thenReturn(response(3L));
        assertThatThrownBy(() -> guard.requireQuotaCapacity("tenant-1", "MAX_CHANNELS", 3L))
                .isInstanceOfSatisfying(PlanEntitlementException.class, exception -> {
                    assertThat(exception.getStatus().value()).isEqualTo(403);
                    assertThat(exception.getMessage()).contains("PLAN_UPGRADE_REQUIRED", "MAX_CHANNELS");
                });
    }

    @Test
    void failsClosedWhenWorkspaceIsUnavailable() {
        when(workspaceClient.getEntitlements("tenant-1")).thenThrow(new IllegalStateException("down"));
        assertThatThrownBy(() -> guard.requireQuotaCapacity("tenant-1", "MAX_CHANNELS", 0L))
                .isInstanceOfSatisfying(PlanEntitlementException.class,
                        exception -> assertThat(exception.getStatus().value()).isEqualTo(503));
    }

    private static ApiResponse<WorkspaceEntitlementsResponse> response(long limit) {
        WorkspaceEntitlementsResponse entitlements = new WorkspaceEntitlementsResponse(
                "ESSENTIAL", 1, Map.of(),
                Map.of("MAX_CHANNELS", new WorkspaceEntitlementsResponse.QuotaValue(limit, false)));
        return ApiResponse.<WorkspaceEntitlementsResponse>builder().data(entitlements).build();
    }
}
