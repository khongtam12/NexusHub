package iuh.fit.workspaceservice.service.billing;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PlanEntitlementGuardTest {
    private static final String TENANT_ID = "tenant-1";

    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private EntitlementService entitlementService;
    @InjectMocks
    private PlanEntitlementGuard guard;

    @Test
    void ensuresSubscriptionBeforeResolvingEntitlements() {
        when(entitlementService.resolve(TENANT_ID)).thenReturn(entitlements(true, 1L, false));

        guard.resolve(TENANT_ID);

        verify(subscriptionService).ensureSubscription(TENANT_ID);
        verify(entitlementService).resolve(TENANT_ID);
    }

    @Test
    void allowsUsageBelowQuota() {
        when(entitlementService.resolve(TENANT_ID)).thenReturn(entitlements(true, 2L, false));

        assertThatCode(() -> guard.requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", 1L))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsUsageAtQuota() {
        when(entitlementService.resolve(TENANT_ID)).thenReturn(entitlements(true, 1L, false));

        assertThatThrownBy(() -> guard.requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", 1L))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(exception.getReason()).contains("PLAN_UPGRADE_REQUIRED", "MAX_BRANDS");
                });
    }

    @Test
    void unlimitedQuotaNeverBlocks() {
        when(entitlementService.resolve(TENANT_ID)).thenReturn(entitlements(true, null, true));

        assertThatCode(() -> guard.requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", Long.MAX_VALUE))
                .doesNotThrowAnyException();
    }

    @Test
    void rejectsDisabledFeature() {
        when(entitlementService.resolve(TENANT_ID)).thenReturn(entitlements(false, 1L, false));

        assertThatThrownBy(() -> guard.requireFeature(TENANT_ID, "MULTIBRAND"))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception ->
                        assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN));
    }

    private ResolvedEntitlements entitlements(boolean multibrand, Long brandLimit, boolean unlimited) {
        return new ResolvedEntitlements("ESSENTIAL", 1,
                Map.of("MULTIBRAND", multibrand),
                Map.of("MAX_BRANDS", new ResolvedEntitlements.QuotaValue(brandLimit, unlimited)));
    }
}
