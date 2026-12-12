package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.PlanFeatureGrantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntitlementServicePhase3Test {
    private static final String TENANT_ID = "tenant-phase3";

    @Mock TenantSubscriptionRepository subscriptionRepository;
    @Mock PlanFeatureGrantRepository featureGrantRepository;
    @Mock PlanQuotaLimitRepository quotaLimitRepository;
    @Mock SubscriptionChangeRepository changeRepository;
    @InjectMocks EntitlementService entitlementService;

    @Test
    void scheduledDowngradeCapsEffectiveQuotasAtTargetPlanLimitsWhileKeepingCurrentFeatures() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("ver-expert", "EXPERT");
        PlanVersion essential = planVersion("ver-essential", "ESSENTIAL");
        TenantSubscription sub = subscription(expert, SubscriptionStatus.ACTIVE, now.plusDays(15));

        SubscriptionChange scheduled = SubscriptionChange.builder()
                .tenantSubscription(sub)
                .targetPlanVersion(essential)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(now.plusDays(15))
                .build();

        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.of(scheduled));
        when(featureGrantRepository.findByPlanVersionId("ver-expert")).thenReturn(List.of(
                grant(expert, "SLA_POLICIES", true),
                grant(expert, "KNOWLEDGE_BASE", true)));
        when(quotaLimitRepository.findByPlanVersionId("ver-expert")).thenReturn(List.of(
                quota(expert, "MAX_KB_SIZE_MB", 10000L, false),
                quota(expert, "MAX_AGENTS", 100L, false),
                quota(expert, "MAX_BRANDS", null, true),
                quota(expert, "MAX_TEAM_INBOXES", null, true),
                quota(expert, "MAX_CHANNELS", null, true)));
        when(quotaLimitRepository.findByPlanVersionId("ver-essential")).thenReturn(List.of(
                quota(essential, "MAX_KB_SIZE_MB", 100L, false),
                quota(essential, "MAX_AGENTS", 1L, false),
                quota(essential, "MAX_BRANDS", 1L, false),
                quota(essential, "MAX_TEAM_INBOXES", 1L, false),
                quota(essential, "MAX_CHANNELS", 3L, false)));

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.FULL);
        assertThat(resolved.planCode()).isEqualTo("EXPERT");
        assertThat(resolved.features().get("SLA_POLICIES")).isTrue();

        assertThat(resolved.quotas().get("MAX_KB_SIZE_MB")).isEqualTo(new ResolvedEntitlements.QuotaValue(100L, false));
        assertThat(resolved.quotas().get("MAX_AGENTS")).isEqualTo(new ResolvedEntitlements.QuotaValue(1L, false));
        assertThat(resolved.quotas().get("MAX_BRANDS")).isEqualTo(new ResolvedEntitlements.QuotaValue(1L, false));
        assertThat(resolved.quotas().get("MAX_TEAM_INBOXES")).isEqualTo(new ResolvedEntitlements.QuotaValue(1L, false));
        assertThat(resolved.quotas().get("MAX_CHANNELS")).isEqualTo(new ResolvedEntitlements.QuotaValue(3L, false));
    }

    @Test
    void scheduledUpgradeDoesNotGrantHigherQuotasEarly() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion essential = planVersion("ver-essential", "ESSENTIAL");
        PlanVersion expert = planVersion("ver-expert", "EXPERT");
        TenantSubscription sub = subscription(essential, SubscriptionStatus.ACTIVE, now.plusDays(15));

        SubscriptionChange scheduled = SubscriptionChange.builder()
                .tenantSubscription(sub)
                .targetPlanVersion(expert)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(now.plusDays(15))
                .build();

        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.of(scheduled));
        when(featureGrantRepository.findByPlanVersionId("ver-essential")).thenReturn(List.of(
                grant(essential, "KNOWLEDGE_BASE", true)));
        when(quotaLimitRepository.findByPlanVersionId("ver-essential")).thenReturn(List.of(
                quota(essential, "MAX_KB_SIZE_MB", 100L, false),
                quota(essential, "MAX_BRANDS", 1L, false)));
        when(quotaLimitRepository.findByPlanVersionId("ver-expert")).thenReturn(List.of(
                quota(expert, "MAX_KB_SIZE_MB", 10000L, false),
                quota(expert, "MAX_BRANDS", null, true)));

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.quotas().get("MAX_KB_SIZE_MB")).isEqualTo(new ResolvedEntitlements.QuotaValue(100L, false));
        assertThat(resolved.quotas().get("MAX_BRANDS")).isEqualTo(new ResolvedEntitlements.QuotaValue(1L, false));
    }

    @Test
    void withoutScheduledChangeCurrentQuotasRemainUncapped() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("ver-expert", "EXPERT");
        TenantSubscription sub = subscription(expert, SubscriptionStatus.ACTIVE, now.plusDays(15));

        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(featureGrantRepository.findByPlanVersionId("ver-expert")).thenReturn(List.of());
        when(quotaLimitRepository.findByPlanVersionId("ver-expert")).thenReturn(List.of(
                quota(expert, "MAX_KB_SIZE_MB", 10000L, false),
                quota(expert, "MAX_BRANDS", null, true)));

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.quotas().get("MAX_KB_SIZE_MB")).isEqualTo(new ResolvedEntitlements.QuotaValue(10000L, false));
        assertThat(resolved.quotas().get("MAX_BRANDS").unlimited()).isTrue();
    }

    @Test
    void minQuotaHandlesUnlimitedAndFiniteCombinations() {
        var unlimited = new ResolvedEntitlements.QuotaValue(null, true);
        var hundred = new ResolvedEntitlements.QuotaValue(100L, false);
        var thousand = new ResolvedEntitlements.QuotaValue(1000L, false);

        assertThat(EntitlementService.minQuota(unlimited, unlimited).unlimited()).isTrue();
        assertThat(EntitlementService.minQuota(unlimited, hundred)).isEqualTo(hundred);
        assertThat(EntitlementService.minQuota(hundred, unlimited)).isEqualTo(hundred);
        assertThat(EntitlementService.minQuota(thousand, hundred)).isEqualTo(hundred);
        assertThat(EntitlementService.minQuota(hundred, thousand)).isEqualTo(hundred);
    }

    private PlanVersion planVersion(String id, String code) {
        SubscriptionPlan plan = SubscriptionPlan.builder().code(code).name(code).build();
        return PlanVersion.builder().id(id).plan(plan).versionNumber(1).status(PlanVersionStatus.PUBLISHED).build();
    }

    private TenantSubscription subscription(PlanVersion version, SubscriptionStatus status, LocalDateTime periodEnd) {
        return TenantSubscription.builder()
                .tenant(Tenant.builder().id(TENANT_ID).build())
                .currentPlanVersion(version)
                .status(status)
                .currentPeriodEnd(periodEnd)
                .build();
    }

    private PlanFeatureGrant grant(PlanVersion version, String key, boolean enabled) {
        return PlanFeatureGrant.builder()
                .planVersion(version)
                .feature(FeatureDefinition.builder().featureKey(key).build())
                .enabled(enabled)
                .build();
    }

    private PlanQuotaLimit quota(PlanVersion version, String key, Long limit, boolean unlimited) {
        return PlanQuotaLimit.builder()
                .planVersion(version)
                .quota(QuotaDefinition.builder().quotaKey(key).build())
                .limitValue(limit)
                .unlimited(unlimited)
                .build();
    }
}

