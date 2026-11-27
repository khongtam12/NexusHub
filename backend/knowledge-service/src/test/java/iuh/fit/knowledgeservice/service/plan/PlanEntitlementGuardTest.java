package iuh.fit.knowledgeservice.service.plan;

import iuh.fit.knowledgeservice.client.WorkspaceEntitlementsClient;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanEntitlementGuardTest {
    @Mock WorkspaceEntitlementsClient workspaceClient;

    @Test
    void permitsProjectedKnowledgeUsageWithinPlanLimit() {
        var guard = guardWithQuota(100L, false);

        assertThatCode(() -> guard.requireQuotaCapacity(
                "tenant-1", "MAX_KB_SIZE_MB", 90L * 1024 * 1024, 10L * 1024 * 1024))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsProjectedKnowledgeUsageAbovePlanLimit() {
        var guard = guardWithQuota(100L, false);

        assertThatThrownBy(() -> guard.requireQuotaCapacity(
                "tenant-1", "MAX_KB_SIZE_MB", 95L * 1024 * 1024, 6L * 1024 * 1024))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode().value()).isEqualTo(403);
                    assertThat(exception.getReason()).contains("PLAN_QUOTA_EXCEEDED");
                    assertThat(exception.getReason()).contains("MAX_KB_SIZE_MB");
                });
    }

    @Test
    void permitsUnlimitedKnowledgeQuota() {
        var guard = guardWithQuota(null, true);

        assertThatCode(() -> guard.requireQuotaCapacity(
                "tenant-1", "MAX_KB_SIZE_MB", Long.MAX_VALUE, Long.MAX_VALUE))
                .doesNotThrowAnyException();
    }

    private PlanEntitlementGuard guardWithQuota(Long limit, boolean unlimited) {
        var entitlements = new WorkspaceEntitlements(
                "ESSENTIAL",
                1,
                Map.of("KNOWLEDGE_BASE", true),
                Map.of("MAX_KB_SIZE_MB", new WorkspaceEntitlements.QuotaValue(limit, unlimited)));
        when(workspaceClient.getEntitlements("tenant-1"))
                .thenReturn(new WorkspaceEntitlementsEnvelope(entitlements));
        return new PlanEntitlementGuard(workspaceClient);
    }
}
