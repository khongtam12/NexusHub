package iuh.fit.workspaceservice.controller;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.exception.GlobalExceptionHandler;
import iuh.fit.workspaceservice.service.TenantService;
import iuh.fit.workspaceservice.service.WorkspaceAccessGuard;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TenantWorkspaceDeletionPermissionTest {
    private final MembershipClient membership = mock(MembershipClient.class);
    private final TenantService tenants = mock(TenantService.class);

    @Test
    void activeOwnerCanRequestDeletion() throws Exception {
        when(membership.getMemberRole("tenant-1", "user-1"))
                .thenReturn(new MemberRoleResponse("OWNER", "ACTIVE", Map.of()));
        mvc().perform(deleteRequest()).andExpect(status().isNoContent());
        verify(tenants).deleteWorkspace("tenant-1", "Test workspace");
    }

    @ParameterizedTest
    @CsvSource({"OWNER,SUSPENDED", "OWNER,", "ADMIN,ACTIVE", "CUSTOM,ACTIVE"})
    void rejectsInactiveOwnerAndNonOwnersEvenWithSettingsWildcard(String role, String state) throws Exception {
        when(membership.getMemberRole("tenant-1", "user-1"))
                .thenReturn(new MemberRoleResponse(role, state, Map.of("settings", Map.of("access", "ALL"))));
        mvc().perform(deleteRequest()).andExpect(status().isForbidden());
        verifyNoInteractions(tenants);
    }

    private org.springframework.test.web.servlet.MockMvc mvc() {
        return MockMvcBuilders.standaloneSetup(new TenantController(tenants, null, new WorkspaceAccessGuard(membership)))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    private org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder deleteRequest() {
        return delete("/api/v1/tenant/tenant-1")
                .header("X-User-Id", "user-1")
                .param("confirmName", "Test workspace");
    }
}
