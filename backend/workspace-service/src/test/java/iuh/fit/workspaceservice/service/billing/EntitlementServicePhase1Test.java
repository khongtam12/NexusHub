package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.billing.PlanFeatureGrantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntitlementServicePhase1Test {
    private static final String TENANT_ID = "tenant-phase1";

    @Mock TenantSubscriptionRepository subscriptionRepository;
    @Mock PlanFeatureGrantRepository featureGrantRepository;
    @Mock PlanQuotaLimitRepository quotaLimitRepository;
    @Mock SubscriptionChangeRepository changeRepository;
    @InjectMocks EntitlementService entitlementService;

    @Test
    void canceledSubscriptionStillWithinPaidPeriodKeepsFullAccess() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.CANCELED, now.plusDays(5), null);
        stubPlanData(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.FULL);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isTrue();
        assertThat(resolved.quotas().get("MAX_KB_SIZE_MB").limit()).isEqualTo(1000L);
    }

    @Test
    void canceledSubscriptionPastPeriodEndEntersExpiredRecoveryWithReferenceQuotas() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.CANCELED, now.minusMinutes(5), null);
        stubPlanData(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.EXPIRED_RECOVERY);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isFalse();
        assertThat(resolved.quotas().get("MAX_KB_SIZE_MB").limit()).isEqualTo(1000L);
    }

    @Test
    void activeSubscriptionPastPeriodWithoutScheduledChangeEntersExpiredRecovery() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.ACTIVE, now.minusMinutes(1), null);
        stubPlanData(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.EXPIRED_RECOVERY);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isFalse();
    }

    @Test
    void activeSubscriptionPastPeriodWithDueScheduledChangeStaysFull() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.ACTIVE, now.minusMinutes(1), null);
        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.of(SubscriptionChange.builder()
                        .status(SubscriptionChangeStatus.SCHEDULED)
                        .effectiveAt(now.minusSeconds(10))
                        .build()));
        stubGrantsAndQuotas(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.FULL);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isTrue();
    }

    @Test
    void activeSubscriptionPastPeriodWithFutureNonDueScheduledChangeEntersExpiredRecovery() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.ACTIVE, now.minusMinutes(1), null);
        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.of(SubscriptionChange.builder()
                        .status(SubscriptionChangeStatus.SCHEDULED)
                        .effectiveAt(now.plusDays(15))
                        .build()));
        stubGrantsAndQuotas(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.EXPIRED_RECOVERY);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isFalse();
    }

    @Test
    void pastDueKeepsFullInsideGracePeriodAndExpiresAfterGracePeriod() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription insideGrace = buildSubscription(SubscriptionStatus.PAST_DUE, now.minusDays(2), null);
        stubPlanData(insideGrace);

        ResolvedEntitlements graceResolved = entitlementService.resolve(TENANT_ID);
        assertThat(graceResolved.accessMode()).isEqualTo(SubscriptionAccessMode.FULL);
        assertThat(graceResolved.features().get("FIN_AI_AGENT")).isTrue();

        TenantSubscription afterGrace = buildSubscription(
                SubscriptionStatus.PAST_DUE,
                now.minusDays(EntitlementService.PAST_DUE_GRACE_DAYS).minusMinutes(1),
                null);
        stubPlanData(afterGrace);

        ResolvedEntitlements expiredResolved = entitlementService.resolve(TENANT_ID);
        assertThat(expiredResolved.accessMode()).isEqualTo(SubscriptionAccessMode.EXPIRED_RECOVERY);
        assertThat(expiredResolved.features().get("FIN_AI_AGENT")).isFalse();
    }

    @Test
    void suspendedSubscriptionIsSeparatedFromExpiredRecovery() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = buildSubscription(SubscriptionStatus.SUSPENDED, now.plusDays(10), null);
        stubPlanData(sub);

        ResolvedEntitlements resolved = entitlementService.resolve(TENANT_ID);

        assertThat(resolved.accessMode()).isEqualTo(SubscriptionAccessMode.SUSPENDED_LOCKED);
        assertThat(resolved.features().get("FIN_AI_AGENT")).isFalse();
    }

    @Test
    void planEntitlementGuardDistinguishesExpiredRecoveryAndSuspendedLocked() {
        SubscriptionService subService = mock(SubscriptionService.class);
        EntitlementService entService = mock(EntitlementService.class);
        PlanEntitlementGuard guard = new PlanEntitlementGuard(subService, entService);

        ResolvedEntitlements expired = new ResolvedEntitlements(
                "ADVANCED", 1, SubscriptionStatus.EXPIRED, SubscriptionAccessMode.EXPIRED_RECOVERY,
                Map.of("MULTIBRAND", false),
                Map.of("MAX_BRANDS", new ResolvedEntitlements.QuotaValue(1L, false)));
        when(entService.resolve("t-exp")).thenReturn(expired);

        assertThatCode(() -> guard.requireCleanupOrActiveAccess("t-exp")).doesNotThrowAnyException();
        assertThatThrownBy(() -> guard.requireQuotaCapacity("t-exp", "MAX_BRANDS", 0L))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_EXPIRED");
                });

        ResolvedEntitlements suspended = new ResolvedEntitlements(
                "ADVANCED", 1, SubscriptionStatus.SUSPENDED, SubscriptionAccessMode.SUSPENDED_LOCKED,
                Map.of("MULTIBRAND", false),
                Map.of("MAX_BRANDS", new ResolvedEntitlements.QuotaValue(1L, false)));
        when(entService.resolve("t-sus")).thenReturn(suspended);

        assertThatThrownBy(() -> guard.requireCleanupOrActiveAccess("t-sus"))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
                    assertThat(ex.getReason()).contains("SUBSCRIPTION_SUSPENDED");
                });
    }

    @Test
    void schedulerAppliesDueChangesBeforeExpiringOverdueSubscriptions() {
        SubscriptionChangeRepository changeRepo = mock(SubscriptionChangeRepository.class);
        TenantSubscriptionRepository subRepo = mock(TenantSubscriptionRepository.class);
        SubscriptionService subService = mock(SubscriptionService.class);
        SubscriptionChangeScheduler scheduler = new SubscriptionChangeScheduler(changeRepo, subRepo, subService);

        when(changeRepo.findDueIds(eq(SubscriptionChangeStatus.SCHEDULED), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of("chg-1"));
        when(subRepo.findOverdueTenantIds(any(LocalDateTime.class), any(LocalDateTime.class), any(Pageable.class)))
                .thenReturn(List.of("tenant-expired"));

        scheduler.applyDueChanges();

        InOrder order = inOrder(subService);
        order.verify(subService).applyScheduledChange(eq("chg-1"), any(LocalDateTime.class));
        order.verify(subService).expireIfOverdue(eq("tenant-expired"), any(LocalDateTime.class));
    }

    private TenantSubscription buildSubscription(
            SubscriptionStatus status, LocalDateTime periodEnd, LocalDateTime trialEndsAt) {
        SubscriptionPlan plan = SubscriptionPlan.builder().id("p-adv").code("ADVANCED").name("Advanced").tierRank(20).build();
        PlanVersion version = PlanVersion.builder().id("pv-adv").plan(plan).versionNumber(1).build();
        return TenantSubscription.builder()
                .id("sub-1")
                .tenant(Tenant.builder().id(TENANT_ID).build())
                .currentPlanVersion(version)
                .status(status)
                .currentPeriodEnd(periodEnd)
                .trialEndsAt(trialEndsAt)
                .build();
    }

    private void stubPlanData(TenantSubscription sub) {
        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.empty());
        stubGrantsAndQuotas(sub);
    }

    private void stubGrantsAndQuotas(TenantSubscription sub) {
        FeatureDefinition finFeature = FeatureDefinition.builder().featureKey("FIN_AI_AGENT").build();
        PlanFeatureGrant grant = PlanFeatureGrant.builder().feature(finFeature).enabled(true).build();
        QuotaDefinition kbQuota = QuotaDefinition.builder().quotaKey("MAX_KB_SIZE_MB").build();
        PlanQuotaLimit limit = PlanQuotaLimit.builder().quota(kbQuota).limitValue(1000L).unlimited(false).build();

        when(featureGrantRepository.findByPlanVersionId(sub.getCurrentPlanVersion().getId()))
                .thenReturn(List.of(grant));
        when(quotaLimitRepository.findByPlanVersionId(sub.getCurrentPlanVersion().getId()))
                .thenReturn(List.of(limit));
    }
}

