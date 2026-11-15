package iuh.fit.conversationservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.conversationservice.client.WorkspaceEntitlementsClient;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class PlanEntitlementGuardTest {
    private static final String TENANT_ID = "tenant-1";

    @Mock
    private WorkspaceEntitlementsClient workspaceClient;
    @InjectMocks
    private PlanEntitlementGuard guard;

    @Test
    void allowsEnabledFeatureAndAvailableQuota() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(ApiResponse.success(entitlements()));

        assertThatCode(() -> guard.requireFeature(TENANT_ID, "OFFICE_HOURS")).doesNotThrowAnyException();
        assertThatCode(() -> guard.requireQuotaCapacity(TENANT_ID, "MAX_TEAM_INBOXES", 9L))
                .doesNotThrowAnyException();
        verify(workspaceClient, times(1)).getEntitlements(TENANT_ID);
    }

    @Test
    void rejectsDisabledFeature() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(ApiResponse.success(entitlements()));

        assertError(() -> guard.requireFeature(TENANT_ID, "SLA_POLICIES"), ErrorCode.PLAN_UPGRADE_REQUIRED);
    }

    @Test
    void rejectsQuotaAtLimit() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(ApiResponse.success(entitlements()));

        assertError(() -> guard.requireQuotaCapacity(TENANT_ID, "MAX_TEAM_INBOXES", 10L),
                ErrorCode.PLAN_UPGRADE_REQUIRED);
    }

    @Test
    void failsClosedWhenWorkspaceServiceIsUnavailable() {
        Request request = Request.create(Request.HttpMethod.GET, "http://workspace", Map.of(), new byte[0],
                StandardCharsets.UTF_8, null);
        when(workspaceClient.getEntitlements(TENANT_ID))
                .thenThrow(new FeignException.ServiceUnavailable("down", request, null, null));

        assertError(() -> guard.requireFeature(TENANT_ID, "OFFICE_HOURS"),
                ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE);
    }

    private WorkspaceEntitlementsResponse entitlements() {
        return new WorkspaceEntitlementsResponse("ADVANCED", 1,
                Map.of("OFFICE_HOURS", true, "SLA_POLICIES", false),
                Map.of("MAX_TEAM_INBOXES", new WorkspaceEntitlementsResponse.QuotaValue(10L, false)));
    }

    private void assertError(Runnable action, ErrorCode expected) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(expected));
    }
}
