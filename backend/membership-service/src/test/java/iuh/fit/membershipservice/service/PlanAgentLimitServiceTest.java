package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.WorkspaceClient;
import iuh.fit.membershipservice.dto.response.ApiResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.repository.MemberRepository;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.times;

class PlanAgentLimitServiceTest {
    private static final String TENANT_ID = "tenant-1";

    private final WorkspaceClient workspaceClient = mock(WorkspaceClient.class);
    private final MemberRepository memberRepository = mock(MemberRepository.class);
    private final PlanAgentLimitService service = new PlanAgentLimitService(workspaceClient, memberRepository);

    @Test
    void allowsAnotherActiveTeammateBelowThePlanLimit() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(entitlements(5L, false));
        when(memberRepository.countByTenantIdAndStatus(TENANT_ID, MembershipStatus.ACTIVE)).thenReturn(4L);

        assertThatCode(() -> service.assertCanAddAgent(TENANT_ID)).doesNotThrowAnyException();
        assertThatCode(() -> service.assertCanAddAgent(TENANT_ID)).doesNotThrowAnyException();
        verify(workspaceClient, times(1)).getEntitlements(TENANT_ID);
    }

    @Test
    void blocksAnotherActiveTeammateAtThePlanLimit() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(entitlements(5L, false));
        when(memberRepository.countByTenantIdAndStatus(TENANT_ID, MembershipStatus.ACTIVE)).thenReturn(5L);

        assertThatThrownBy(() -> service.assertCanAddAgent(TENANT_ID))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.AGENT_LIMIT_REACHED));
    }

    @Test
    void unlimitedPlanDoesNotCountMembers() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenReturn(entitlements(null, true));

        assertThatCode(() -> service.assertCanAddAgent(TENANT_ID)).doesNotThrowAnyException();
        verify(memberRepository, never()).countByTenantIdAndStatus(TENANT_ID, MembershipStatus.ACTIVE);
    }

    @Test
    void failsClosedWhenEntitlementsCannotBeResolved() {
        when(workspaceClient.getEntitlements(TENANT_ID)).thenThrow(new IllegalStateException("offline"));

        assertThatThrownBy(() -> service.assertCanAddAgent(TENANT_ID))
                .isInstanceOfSatisfying(AppException.class,
                        exception -> assertThat(exception.getErrorCode())
                                .isEqualTo(ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE));
    }

    private ApiResponse<WorkspaceEntitlementsResponse> entitlements(Long limit, boolean unlimited) {
        return ApiResponse.success(new WorkspaceEntitlementsResponse(
                "ESSENTIAL", 1, Map.of(),
                Map.of(PlanAgentLimitService.MAX_AGENTS,
                        new WorkspaceEntitlementsResponse.QuotaValue(limit, unlimited))));
    }
}
