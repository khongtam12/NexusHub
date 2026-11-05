package iuh.fit.identityservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import feign.Request;
import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.dto.response.WorkspaceMemberResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkspaceSessionServiceTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CALLER = "caller";

    @Mock
    private MembershipClient membershipClient;
    @Mock
    private UserSessionService userSessionService;

    private WorkspaceSessionService service;

    @BeforeEach
    void setUp() {
        service = new WorkspaceSessionService(membershipClient, userSessionService, new ObjectMapper());
        when(membershipClient.getWorkspaceMembers(eq(TENANT_ID), anyInt())).thenReturn(List.of(
                new WorkspaceMemberResponse(CALLER, "ADMIN"),
                new WorkspaceMemberResponse("owner-2", "OWNER"),
                new WorkspaceMemberResponse("admin-2", "ADMIN"),
                new WorkspaceMemberResponse("agent-1", "AGENT"),
                new WorkspaceMemberResponse(null, "AGENT")));
    }

    private void caller(String role, String status, String permissions) {
        when(membershipClient.getMemberDetail(TENANT_ID, CALLER)).thenReturn(Map.of("role", role, "status", status));
        when(membershipClient.getMemberPermissionsJson(TENANT_ID, CALLER)).thenReturn(permissions);
    }

    private void assertDenied() {
        assertThatThrownBy(() -> service.signOutTeammates(TENANT_ID, CALLER))
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.WORKSPACE_ACTION_FORBIDDEN));
        verify(userSessionService, never()).signOutUsers(any());
    }

    @Test
    void ownerSignsOutEveryoneExceptThemselves() {
        caller("OWNER", "ACTIVE", "{}");

        int signedOut = service.signOutTeammates(TENANT_ID, CALLER);

        assertThat(signedOut).isEqualTo(3);
        verify(userSessionService).signOutUsers(List.of("owner-2", "admin-2", "agent-1"));
    }

    @Test
    void adminCannotSignOutOwners() {
        caller("ADMIN", "ACTIVE", "{}");

        int signedOut = service.signOutTeammates(TENANT_ID, CALLER);

        assertThat(signedOut).isEqualTo(2);
        verify(userSessionService).signOutUsers(List.of("admin-2", "agent-1"));
    }

    @Test
    void customRoleWithSecurityPermissionIsAllowedButCannotSignOutOwners() {
        caller("CUSTOM", "ACTIVE", "{\"settings\":{\"access\":\"CUSTOM\",\"granted\":[\"settings:general\"]}}");

        service.signOutTeammates(TENANT_ID, CALLER);

        verify(userSessionService).signOutUsers(List.of("admin-2", "agent-1"));
    }

    @Test
    void customRoleWithFullSettingsAccessIsAllowed() {
        caller("CUSTOM", "ACTIVE", "{\"settings\":{\"access\":\"ALL\"}}");

        service.signOutTeammates(TENANT_ID, CALLER);

        verify(userSessionService).signOutUsers(List.of("admin-2", "agent-1"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{}",
            "{\"inbox\":{\"access\":\"ALL\"}}",
            "{\"settings\":{\"access\":\"NONE\"}}",
            "{\"settings\":{\"access\":\"CUSTOM\",\"granted\":[\"settings:teammates\"]}}",
            "not-json"
    })
    void memberWithoutThePermissionIsDenied(String permissions) {
        caller("AGENT", "ACTIVE", permissions);

        assertDenied();
    }

    @Test
    void suspendedOwnerIsDenied() {
        caller("OWNER", "SUSPENDED", "{}");

        assertDenied();
    }

    @Test
    void nonMemberIsDenied() {
        when(membershipClient.getMemberDetail(TENANT_ID, CALLER)).thenReturn(null);

        assertDenied();
    }

    @Test
    void membershipFailureDenies() {
        Request request = Request.create(Request.HttpMethod.GET, "http://membership", Map.of(), new byte[0],
                StandardCharsets.UTF_8, null);
        when(membershipClient.getMemberDetail(TENANT_ID, CALLER))
                .thenThrow(new FeignException.ServiceUnavailable("down", request, null, null));

        assertDenied();
    }

    @Test
    void missingIdentityIsDenied() {
        assertThatThrownBy(() -> service.signOutTeammates(TENANT_ID, null)).isInstanceOf(AppException.class);
        assertThatThrownBy(() -> service.signOutTeammates(" ", CALLER)).isInstanceOf(AppException.class);
        verify(membershipClient, never()).getWorkspaceMembers(any(), anyInt());
        verify(userSessionService, never()).signOutUsers(any());
    }
}
