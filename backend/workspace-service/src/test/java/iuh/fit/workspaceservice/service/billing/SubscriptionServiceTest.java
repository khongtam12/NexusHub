package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanVersionRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SubscriptionServiceTest {
    private static final String TENANT_ID = "tenant-1";

    @Mock TenantSubscriptionRepository subscriptionRepository;
    @Mock PlanVersionRepository versionRepository;
    @Mock TenantRepository tenantRepository;
    @Mock BrandRepository brandRepository;
    @Mock MembershipClient membershipClient;
    @Mock EntitlementService entitlementService;
    @Mock SubscriptionChangeRepository changeRepository;
    @Mock RabbitTemplate rabbitTemplate;
    @Mock PlanDowngradeQuotaValidator quotaValidator;
    @InjectMocks SubscriptionService service;

    @Test
    void startDefaultTrialUsesEssentialPlanByDefault() {
        Tenant tenant = Tenant.builder().id(TENANT_ID).build();
        PlanVersion essential = version("ESSENTIAL", 10);
        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.empty());
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                eq("ESSENTIAL"), eq(PlanVersionStatus.PUBLISHED)))
                .thenReturn(Optional.of(essential));
        when(subscriptionRepository.save(any(TenantSubscription.class))).thenAnswer(i -> i.getArgument(0));

        TenantSubscription created = service.startDefaultTrial(tenant);

        assertThat(created.getCurrentPlanVersion().getPlan().getCode()).isEqualTo("ESSENTIAL");
        assertThat(created.getStatus()).isEqualTo(SubscriptionStatus.TRIAL);
    }

    @Test
    void trialCanConvertToAnyPaidPlanWithoutRestartingTrial() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.TRIAL);
        PlanVersion target = version("ESSENTIAL", 10);
        stub(subscription, target);

        var preview = service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ESSENTIAL", BillingCycle.MONTHLY));

        assertThat(preview.action()).isEqualTo("CONVERT_TRIAL_TO_PAID");
        assertThat(preview.checkoutRequired()).isTrue();
        assertThat(preview.effectiveImmediately()).isTrue();
        assertThat(preview.warnings()).anyMatch(value -> value.contains("will not restart"));
    }

    @Test
    void expiredTrialBecomesExpiredAndReactivatesAsPaidWithoutNewTrial() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.TRIAL);
        subscription.setTrialEndsAt(LocalDateTime.now(ZoneOffset.UTC).minusMinutes(1));
        PlanVersion target = subscription.getCurrentPlanVersion();
        stub(subscription, target);
        when(subscriptionRepository.save(subscription)).thenReturn(subscription);

        var preview = service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.ANNUAL));

        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(subscription.getTrialConsumedAt()).isEqualTo(subscription.getTrialEndsAt());
        assertThat(preview.action()).isEqualTo("REACTIVATE_SUBSCRIPTION");
        assertThat(preview.checkoutRequired()).isTrue();
        verify(subscriptionRepository).save(subscription);
    }

    @Test
    void activeSamePlanAndCycleCannotBePurchasedAgain() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        stub(subscription, subscription.getCurrentPlanVersion());

        assertThatThrownBy(() -> service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.MONTHLY)))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception.getReason()).contains("PLAN_ALREADY_ACTIVE");
                });
    }

    @Test
    void activeSamePlanCanChangeBillingCycleForNextPeriod() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        stub(subscription, subscription.getCurrentPlanVersion());

        var preview = service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.ANNUAL));

        assertThat(preview.action()).isEqualTo("CHANGE_BILLING_CYCLE");
        assertThat(preview.checkoutRequired()).isTrue();
        assertThat(preview.effectiveImmediately()).isFalse();
    }

    @Test
    void activeSamePlanAndCycleCanBeRenewedEarlyForTheNextPeriod() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        subscription.setCurrentPeriodEnd(LocalDateTime.of(2027, 12, 1, 0, 0));
        stub(subscription, subscription.getCurrentPlanVersion());

        var preview = service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.MONTHLY, true));

        assertThat(preview.action()).isEqualTo("RENEW_EARLY");
        assertThat(preview.checkoutRequired()).isTrue();
        assertThat(preview.effectiveImmediately()).isFalse();
        assertThat(preview.warnings()).anyMatch(value -> value.contains("2027-12-01T00:00"));
        assertThat(preview.warnings()).anyMatch(value -> value.contains("2028-01-01T00:00"));
    }

    @Test
    void canceledSubscriptionCanPurchaseTheSamePlanAgain() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.CANCELED);
        stub(subscription, subscription.getCurrentPlanVersion());

        var preview = service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.MONTHLY));

        assertThat(preview.action()).isEqualTo("REACTIVATE_SUBSCRIPTION");
        assertThat(preview.checkoutRequired()).isTrue();
    }

    @Test
    void simulateCheckoutActivatesUpgradeImmediatelyAndRecordsAppliedChange() {
        TenantSubscription subscription = subscription("ESSENTIAL", 10, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        PlanVersion target = version("ADVANCED", 20);
        stub(subscription, target);
        when(subscriptionRepository.save(any(TenantSubscription.class))).thenAnswer(i -> i.getArgument(0));
        when(changeRepository.save(any(SubscriptionChange.class))).thenAnswer(i -> i.getArgument(0));

        var overview = service.simulateCheckout(TENANT_ID, "owner-1",
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.ANNUAL));

        assertThat(overview.planCode()).isEqualTo("ADVANCED");
        assertThat(overview.status()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(overview.billingCycle()).isEqualTo(BillingCycle.ANNUAL);
        verify(changeRepository).save(any(SubscriptionChange.class));
    }

    @Test
    void simulateCheckoutSchedulesNextPeriodAndBlocksDuplicatePaidChange() {
        TenantSubscription subscription = subscription("EXPERT", 30, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        PlanVersion target = version("ADVANCED", 20);
        stub(subscription, target);
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.of(SubscriptionChange.builder().id("change-1").build()));

        assertThatThrownBy(() -> service.previewChange(TENANT_ID,
                new SubscriptionChangePreviewRequest("ADVANCED", BillingCycle.MONTHLY)))
                .isInstanceOfSatisfying(ResponseStatusException.class, exception -> {
                    assertThat(exception.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(exception.getReason()).contains("PAID_NEXT_PERIOD_ALREADY_SCHEDULED");
                });
    }

    @Test
    void simulateCheckoutImmediateUpgradeShiftsExistingScheduledChangeToNewPeriodEnd() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        PlanVersion scheduledTarget = version("ESSENTIAL", 10);
        subscription.setScheduledPlanVersion(scheduledTarget);

        SubscriptionChange existingScheduled = SubscriptionChange.builder()
                .id("change-scheduled")
                .tenantSubscription(subscription)
                .targetPlanVersion(scheduledTarget)
                .targetBillingCycle(BillingCycle.MONTHLY)
                .changeType(SubscriptionChangeType.DOWNGRADE)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(5))
                .build();

        PlanVersion upgradeTarget = version("EXPERT", 30);
        stub(subscription, upgradeTarget);
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.of(existingScheduled));
        when(subscriptionRepository.save(any(TenantSubscription.class))).thenAnswer(i -> i.getArgument(0));
        when(changeRepository.save(any(SubscriptionChange.class))).thenAnswer(i -> i.getArgument(0));

        var overview = service.simulateCheckout(TENANT_ID, "owner-1",
                new SubscriptionChangePreviewRequest("EXPERT", BillingCycle.MONTHLY, false, true));

        assertThat(overview.planCode()).isEqualTo("EXPERT");
        assertThat(overview.scheduledPlanCode()).isEqualTo("ESSENTIAL");
        assertThat(existingScheduled.getEffectiveAt()).isEqualTo(subscription.getCurrentPeriodEnd());
    }

    @Test
    void simulateCheckoutCanScheduleUpgradeForNextPeriodWhenApplyImmediatelyIsFalse() {
        TenantSubscription subscription = subscription("ADVANCED", 20, SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(BillingCycle.MONTHLY);
        LocalDateTime periodEnd = LocalDateTime.now(ZoneOffset.UTC).plusDays(12);
        subscription.setCurrentPeriodEnd(periodEnd);

        PlanVersion upgradeTarget = version("EXPERT", 30);
        stub(subscription, upgradeTarget);
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                TENANT_ID, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.empty());
        when(subscriptionRepository.save(any(TenantSubscription.class))).thenAnswer(i -> i.getArgument(0));
        when(changeRepository.save(any(SubscriptionChange.class))).thenAnswer(i -> i.getArgument(0));

        var overview = service.simulateCheckout(TENANT_ID, "owner-1",
                new SubscriptionChangePreviewRequest("EXPERT", BillingCycle.MONTHLY, false, false));

        assertThat(overview.planCode()).isEqualTo("ADVANCED");
        assertThat(overview.scheduledPlanCode()).isEqualTo("EXPERT");
    }

    @Test
    void appliesDueScheduledChangeExactlyToItsPrepaidPeriod() {
        TenantSubscription subscription = subscription("EXPERT", 30, SubscriptionStatus.ACTIVE);
        PlanVersion target = version("ADVANCED", 20);
        LocalDateTime effectiveAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        SubscriptionChange change = SubscriptionChange.builder()
                .id("change-1")
                .tenantSubscription(subscription)
                .targetPlanVersion(target)
                .targetBillingCycle(BillingCycle.ANNUAL)
                .changeType(SubscriptionChangeType.DOWNGRADE)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(effectiveAt)
                .requestedByUserId("owner-1")
                .build();
        subscription.setScheduledPlanVersion(target);

        when(changeRepository.findByIdForUpdate("change-1")).thenReturn(Optional.of(change));
        when(subscriptionRepository.save(subscription)).thenReturn(subscription);
        when(changeRepository.save(change)).thenReturn(change);

        boolean applied = service.applyScheduledChange(
                "change-1", effectiveAt.plusMinutes(2));

        assertThat(applied).isTrue();
        assertThat(subscription.getCurrentPlanVersion()).isSameAs(target);
        assertThat(subscription.getScheduledPlanVersion()).isNull();
        assertThat(subscription.getBillingCycle()).isEqualTo(BillingCycle.ANNUAL);
        assertThat(subscription.getCurrentPeriodStart()).isEqualTo(effectiveAt);
        assertThat(subscription.getCurrentPeriodEnd()).isEqualTo(effectiveAt.plusYears(1));
        assertThat(change.getStatus()).isEqualTo(SubscriptionChangeStatus.APPLIED);
        verify(rabbitTemplate).convertAndSend(
                eq(iuh.fit.workspaceservice.config.SubscriptionEventsConfig.EXCHANGE),
                eq(iuh.fit.workspaceservice.config.SubscriptionEventsConfig.ENTITLEMENTS_CHANGED),
                any(iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent.class));
    }

    @Test
    void doesNotApplyScheduledChangeBeforeItsEffectiveTime() {
        LocalDateTime effectiveAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        SubscriptionChange change = SubscriptionChange.builder()
                .id("change-1")
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(effectiveAt)
                .build();
        when(changeRepository.findByIdForUpdate("change-1")).thenReturn(Optional.of(change));

        boolean applied = service.applyScheduledChange(
                "change-1", effectiveAt.minusSeconds(1));

        assertThat(applied).isFalse();
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void doesNotApplyScheduledChangeWhenSubscriptionIsSuspended() {
        TenantSubscription subscription = subscription("EXPERT", 30, SubscriptionStatus.SUSPENDED);
        PlanVersion target = version("ESSENTIAL", 10);
        LocalDateTime effectiveAt = LocalDateTime.of(2026, 12, 1, 0, 0);
        SubscriptionChange change = SubscriptionChange.builder()
                .id("change-suspended")
                .tenantSubscription(subscription)
                .targetPlanVersion(target)
                .targetBillingCycle(BillingCycle.MONTHLY)
                .changeType(SubscriptionChangeType.DOWNGRADE)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(effectiveAt)
                .requestedByUserId("owner-1")
                .build();

        when(changeRepository.findByIdForUpdate("change-suspended")).thenReturn(Optional.of(change));
        when(subscriptionRepository.findByTenantIdForUpdate(TENANT_ID)).thenReturn(Optional.of(subscription));

        boolean applied = service.applyScheduledChange("change-suspended", effectiveAt.plusMinutes(5));

        assertThat(applied).isFalse();
        assertThat(subscription.getStatus()).isEqualTo(SubscriptionStatus.SUSPENDED);
        assertThat(change.getStatus()).isEqualTo(SubscriptionChangeStatus.SCHEDULED);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void tryFulfillPaidOrderChangeReturnsDeferredSuspendedWithoutThrowing() {
        TenantSubscription subscription = subscription("EXPERT", 30, SubscriptionStatus.SUSPENDED);
        when(subscriptionRepository.findByTenantIdForUpdate(TENANT_ID)).thenReturn(Optional.of(subscription));

        SubscriptionService.FulfillmentOutcome outcome = service.tryFulfillPaidOrderChange(
                TENANT_ID,
                "owner-1",
                new SubscriptionChangePreviewRequest("EXPERT", BillingCycle.MONTHLY, false, true));

        assertThat(outcome).isEqualTo(SubscriptionService.FulfillmentOutcome.DEFERRED_SUSPENDED);
        verify(subscriptionRepository, never()).save(any());
    }

    @Test
    void fulfillPaidOrderChangeRejectsSuspendedSubscriptionWith409() {
        TenantSubscription subscription = subscription("EXPERT", 30, SubscriptionStatus.SUSPENDED);
        when(subscriptionRepository.findByTenantIdForUpdate(TENANT_ID)).thenReturn(Optional.of(subscription));

        assertThatThrownBy(() -> service.fulfillPaidOrderChange(
                TENANT_ID,
                "owner-1",
                new SubscriptionChangePreviewRequest("EXPERT", BillingCycle.MONTHLY, false, true)))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("SUBSCRIPTION_SUSPENDED");

        verify(subscriptionRepository, never()).save(any());
    }

    private void stub(TenantSubscription subscription, PlanVersion target) {
        when(subscriptionRepository.findByTenantId(TENANT_ID)).thenReturn(Optional.of(subscription));
        when(versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                eq(target.getPlan().getCode()), eq(PlanVersionStatus.PUBLISHED)))
                .thenReturn(Optional.of(target));
    }

    private TenantSubscription subscription(String planCode, int rank, SubscriptionStatus status) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        return TenantSubscription.builder()
                .id("subscription-1")
                .tenant(Tenant.builder().id(TENANT_ID).build())
                .currentPlanVersion(version(planCode, rank))
                .status(status)
                .trialStartedAt(now.minusDays(5))
                .trialEndsAt(now.plusDays(9))
                .currentPeriodStart(now.minusDays(5))
                .currentPeriodEnd(now.plusDays(9))
                .build();
    }

    private PlanVersion version(String code, int rank) {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id("plan-" + code).code(code).name(code).tierRank(rank).build();
        return PlanVersion.builder().id("version-" + code).plan(plan).versionNumber(1)
                .status(PlanVersionStatus.PUBLISHED).build();
    }
}
