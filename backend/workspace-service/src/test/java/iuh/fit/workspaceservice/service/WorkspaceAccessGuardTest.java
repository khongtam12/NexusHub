package iuh.fit.workspaceservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkspaceAccessGuardTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String USER_ID = "user-1";

    @Mock
    private MembershipClient membershipClient;

    @InjectMocks
    private WorkspaceAccessGuard guard;

    private void memberHasRole(String role) {
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID))
                .thenReturn(new MemberRoleResponse(role, "ACTIVE", null));
    }

    private void assertForbidden(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class, exception ->
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    @Test
    void ownerPassesBothChecks() {
        memberHasRole("OWNER");

        assertThatCode(() -> guard.requireOwner(TENANT_ID, USER_ID)).doesNotThrowAnyException();
        assertThatCode(() -> guard.requireOwnerOrAdmin(TENANT_ID, USER_ID)).doesNotThrowAnyException();
    }

    @Test
    void adminCannotDeleteButCanEditSettings() {
        memberHasRole("ADMIN");

        assertForbidden(() -> guard.requireOwner(TENANT_ID, USER_ID));
        assertThatCode(() -> guard.requireOwnerOrAdmin(TENANT_ID, USER_ID)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @ValueSource(strings = {"AGENT", "MEMBER", "CUSTOM"})
    void otherRolesAreForbidden(String role) {
        memberHasRole(role);

        assertForbidden(() -> guard.requireOwner(TENANT_ID, USER_ID));
        assertForbidden(() -> guard.requireOwnerOrAdmin(TENANT_ID, USER_ID));
    }

    @Test
    void nonMemberIsForbidden() {
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID)).thenReturn(null);

        assertForbidden(() -> guard.requireOwnerOrAdmin(TENANT_ID, USER_ID));
    }

    @Test
    void missingCallerIsForbiddenWithoutCallingMembership() {
        assertForbidden(() -> guard.requireOwner(TENANT_ID, null));
        verifyNoInteractions(membershipClient);
    }

    @Test
    void oldResponseWithoutEffectivePermissionsDoesNotGrantSettingsToAdmin() {
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID)).thenReturn(new MemberRoleResponse("ADMIN"));
        assertForbidden(() -> guard.requireSettingsPermission(TENANT_ID, USER_ID, "settings:general"));
    }

    @Test
    void customRoleWithGeneralCanEditSettingsButNotBilling() {
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID)).thenReturn(new MemberRoleResponse(
                "CUSTOM", "ACTIVE", Map.of("settings", Map.of("access", "SOME",
                "granted", java.util.List.of("settings:general")))));
        assertThatCode(() -> guard.requireSettingsPermission(TENANT_ID, USER_ID, "settings:general"))
                .doesNotThrowAnyException();
        assertForbidden(() -> guard.requireSettingsPermission(TENANT_ID, USER_ID, "settings:billing"));
    }

    @Test
    void membershipFailureDenies() {
        Request request = Request.create(Request.HttpMethod.GET, "http://membership", Map.of(), new byte[0],
                StandardCharsets.UTF_8, null);
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID))
                .thenThrow(new FeignException.ServiceUnavailable("down", request, null, null));

        assertForbidden(() -> guard.requireOwner(TENANT_ID, USER_ID));
    }
}
