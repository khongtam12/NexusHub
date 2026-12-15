package iuh.fit.knowledgeservice.config;

import iuh.fit.knowledgeservice.client.WorkspaceEntitlementsClient;
import iuh.fit.knowledgeservice.service.plan.PlanEntitlementGuard;
import iuh.fit.knowledgeservice.service.plan.WorkspaceEntitlements;
import iuh.fit.knowledgeservice.service.plan.WorkspaceEntitlementsEnvelope;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PlanEntitlementWebConfigPhase1Test {

    @Test
    void expiredRecoveryAllowsOwnerOnAllowlistedCleanupDeleteAndRead() {
        WorkspaceEntitlementsClient client = mock(WorkspaceEntitlementsClient.class);
        when(client.getEntitlements("t1")).thenReturn(new WorkspaceEntitlementsEnvelope(
                new WorkspaceEntitlements("ADVANCED", 1, "EXPIRED", "EXPIRED_RECOVERY",
                        Map.of("KNOWLEDGE_BASE", false, "PUBLIC_HELP_CENTER", false),
                        Map.of("MAX_KB_SIZE_MB", new WorkspaceEntitlements.QuotaValue(1000L, false)))));
        PlanEntitlementGuard guard = new PlanEntitlementGuard(client);
        var interceptor = new PlanEntitlementWebConfig.KnowledgePlanInterceptor(() -> guard);

        MockHttpServletRequest deleteReq = new MockHttpServletRequest("DELETE", "/api/v1/knowledge/sources/src-1");
        deleteReq.addHeader("X-Tenant-Id", "t1");
        deleteReq.addHeader("X-User-Role", "OWNER");
        assertThat(interceptor.preHandle(deleteReq, new MockHttpServletResponse(), new Object())).isTrue();

        MockHttpServletRequest listReq = new MockHttpServletRequest("GET", "/api/v1/knowledge/sources");
        listReq.addHeader("X-Tenant-Id", "t1");
        listReq.addHeader("X-User-Role", "ADMIN");
        assertThat(interceptor.preHandle(listReq, new MockHttpServletResponse(), new Object())).isTrue();
    }

    @Test
    void expiredRecoveryRejectsAgentOnCleanupAndRejectsWritesAndPublicHelpCenter() {
        WorkspaceEntitlementsClient client = mock(WorkspaceEntitlementsClient.class);
        when(client.getEntitlements("t1")).thenReturn(new WorkspaceEntitlementsEnvelope(
                new WorkspaceEntitlements("ADVANCED", 1, "EXPIRED", "EXPIRED_RECOVERY",
                        Map.of("KNOWLEDGE_BASE", false, "PUBLIC_HELP_CENTER", false),
                        Map.of("MAX_KB_SIZE_MB", new WorkspaceEntitlements.QuotaValue(1000L, false)))));
        PlanEntitlementGuard guard = new PlanEntitlementGuard(client);
        var interceptor = new PlanEntitlementWebConfig.KnowledgePlanInterceptor(() -> guard);

        MockHttpServletRequest agentDelete = new MockHttpServletRequest("DELETE", "/api/v1/knowledge/sources/src-1");
        agentDelete.addHeader("X-Tenant-Id", "t1");
        agentDelete.addHeader("X-User-Role", "AGENT");
        assertThatThrownBy(() -> interceptor.preHandle(agentDelete, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_EXPIRED");
                });

        MockHttpServletRequest ownerPost = new MockHttpServletRequest("POST", "/api/v1/knowledge/sources");
        ownerPost.addHeader("X-Tenant-Id", "t1");
        ownerPost.addHeader("X-User-Role", "OWNER");
        assertThatThrownBy(() -> interceptor.preHandle(ownerPost, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_EXPIRED");
                });

        MockHttpServletRequest publicReq = new MockHttpServletRequest("GET", "/api/v1/knowledge/public/t1/articles");
        assertThatThrownBy(() -> interceptor.preHandle(publicReq, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_EXPIRED");
                });
    }

    @Test
    void suspendedLockedRejectsEvenOwnerCleanupDelete() {
        WorkspaceEntitlementsClient client = mock(WorkspaceEntitlementsClient.class);
        when(client.getEntitlements("t1")).thenReturn(new WorkspaceEntitlementsEnvelope(
                new WorkspaceEntitlements("ADVANCED", 1, "SUSPENDED", "SUSPENDED_LOCKED",
                        Map.of("KNOWLEDGE_BASE", false),
                        Map.of("MAX_KB_SIZE_MB", new WorkspaceEntitlements.QuotaValue(1000L, false)))));
        PlanEntitlementGuard guard = new PlanEntitlementGuard(client);
        var interceptor = new PlanEntitlementWebConfig.KnowledgePlanInterceptor(() -> guard);

        MockHttpServletRequest ownerDelete = new MockHttpServletRequest("DELETE", "/api/v1/knowledge/sources/src-1");
        ownerDelete.addHeader("X-Tenant-Id", "t1");
        ownerDelete.addHeader("X-User-Role", "OWNER");
        assertThatThrownBy(() -> interceptor.preHandle(ownerDelete, new MockHttpServletResponse(), new Object()))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_SUSPENDED");
                });
    }

    @Test
    void internalRoutesBypassKnowledgeFeatureInterceptor() {
        WorkspaceEntitlementsClient client = mock(WorkspaceEntitlementsClient.class);
        PlanEntitlementGuard guard = new PlanEntitlementGuard(client);
        var interceptor = new PlanEntitlementWebConfig.KnowledgePlanInterceptor(() -> guard);

        MockHttpServletRequest internalReq = new MockHttpServletRequest(
                "GET", "/api/v1/knowledge/internal/tenants/t1/storage-usage");
        assertThat(interceptor.preHandle(internalReq, new MockHttpServletResponse(), new Object())).isTrue();
        verifyNoInteractions(client);
    }
}

