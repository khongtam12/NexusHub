package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.BillingOrder;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.model.billing.PaymentTransaction;
import iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus;
import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeType;
import iuh.fit.workspaceservice.model.billing.SubscriptionPlan;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminSubscriptionSuspensionTest {

    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private TenantSubscriptionRepository subscriptionRepository;
    @Mock
    private SubscriptionChangeRepository changeRepository;
    @Mock
    private BillingOrderRepository billingOrderRepository;
    @Mock
    private PaymentTransactionRepository paymentTransactionRepository;
    @Mock
    private EntitlementService entitlementService;
    @Mock
    private PlanDowngradeQuotaValidator quotaValidator;
    @Mock
    private SubscriptionService subscriptionService;
    @Mock
    private AdminAuditRecorder adminAuditRecorder;

    private AdminSubscriptionService service;
    private final AdminActor superAdmin = new AdminActor("admin-1", "admin@nexushub.local", AdminSystemRole.SUPER_ADMIN);

    @BeforeEach
    void setUp() {
        service = new AdminSubscriptionService(
                tenantRepository,
                subscriptionRepository,
                changeRepository,
                billingOrderRepository,
                paymentTransactionRepository,
                entitlementService,
                quotaValidator,
                subscriptionService,
                adminAuditRecorder,
                null);
    }

    @Test
    void suspendSubscription_savesPriorTrialStatus_recordsAudit_andPublishesEvent() {
        String tenantId = "t-trial";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = subscription(tenantId, planVersion("ESSENTIAL", "Essential", 1),
                SubscriptionStatus.TRIAL, null, now.plusDays(10), now.plusDays(10));

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "ESSENTIAL", 1, SubscriptionStatus.SUSPENDED, SubscriptionAccessMode.SUSPENDED_LOCKED, Map.of(), Map.of()));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        var response = service.suspendSubscription(tenantId, "Abuse report #42", superAdmin);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.SUSPENDED);
        assertThat(sub.getSuspendedFromStatus()).isEqualTo(SubscriptionStatus.TRIAL);
        assertThat(response.effectiveStatus()).isEqualTo("SUSPENDED");
        assertThat(response.overview().suspendedFromStatus()).isEqualTo("TRIAL");
        verify(adminAuditRecorder).record(eq(superAdmin), eq(TenantAdminAction.SUSPEND_SUBSCRIPTION),
                eq(tenantId), any(), any(), eq("Abuse report #42"));
        verify(subscriptionService).publishEntitlementChanged(tenantId);
    }

    @Test
    void suspendSubscription_auditFailure_doesNotPublishEntitlementEvent() {
        String tenantId = "t-rollback";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        TenantSubscription sub = subscription(tenantId, planVersion("EXPERT", "Expert", 1),
                SubscriptionStatus.ACTIVE, null, null, now.plusDays(20));

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        doThrow(new IllegalStateException("Audit service unavailable"))
                .when(adminAuditRecorder)
                .record(any(), any(), any(), any(), any(), any());

        assertThatThrownBy(() -> service.suspendSubscription(tenantId, "Fraud check", superAdmin))
                .isInstanceOf(IllegalStateException.class);

        verify(subscriptionService, never()).publishEntitlementChanged(any());
    }

    @Test
    void liftSuspension_restoresTrialWhenStillValid_neverTurnsIntoActive() {
        String tenantId = "t-trial-lift";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        // Trial sets both trialEndsAt and currentPeriodEnd to now + 10 days
        TenantSubscription sub = subscription(tenantId, planVersion("ESSENTIAL", "Essential", 1),
                SubscriptionStatus.SUSPENDED, SubscriptionStatus.TRIAL, now.plusDays(10), now.plusDays(10));

        stubLiftCommon(tenantId, sub, SubscriptionStatus.TRIAL, SubscriptionAccessMode.FULL);

        var response = service.liftSuspension(tenantId, "Resolved false positive", superAdmin);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.TRIAL);
        assertThat(sub.getSuspendedFromStatus()).isNull();
        assertThat(response.effectiveStatus()).isEqualTo("TRIAL");
        verify(adminAuditRecorder).record(eq(superAdmin), eq(TenantAdminAction.LIFT_SUBSCRIPTION_SUSPENSION),
                eq(tenantId), any(), any(), eq("Resolved false positive"));
        verify(subscriptionService).publishEntitlementChanged(tenantId);
    }

    @Test
    void resolveRestoredStatus_handlesExpired_canceled_andNullLegacyStatusSafely() {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion pv = planVersion("EXPERT", "Expert", 1);

        TenantSubscription expiredTrial = subscription("t1", pv, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.TRIAL, now.minusDays(1), now.minusDays(1));
        assertThat(AdminSubscriptionService.resolveRestoredStatus(expiredTrial, now))
                .isEqualTo(SubscriptionStatus.EXPIRED);

        TenantSubscription canceledStillValid = subscription("t2", pv, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.CANCELED, null, now.plusDays(5));
        assertThat(AdminSubscriptionService.resolveRestoredStatus(canceledStillValid, now))
                .isEqualTo(SubscriptionStatus.CANCELED);

        TenantSubscription legacyNullOrigin = subscription("t3", pv, SubscriptionStatus.SUSPENDED,
                null, null, now.plusDays(20));
        assertThat(AdminSubscriptionService.resolveRestoredStatus(legacyNullOrigin, now))
                .isEqualTo(SubscriptionStatus.EXPIRED);
    }

    @Test
    void liftSuspension_appliesDueScheduledChangeFromOriginalEffectiveAt_andExpiresIfNewPeriodAlreadyEnded() {
        String tenantId = "t-sched-expired";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        PlanVersion essential = planVersion("ESSENTIAL", "Essential", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.ACTIVE, null, now.minusDays(40));

        // Scheduled change was due 40 days ago for 1 month -> new period ended 10 days ago
        SubscriptionChange dueChange = SubscriptionChange.builder()
                .id("chg-due-old")
                .tenantSubscription(sub)
                .targetPlanVersion(essential)
                .targetBillingCycle(BillingCycle.MONTHLY)
                .changeType(SubscriptionChangeType.DOWNGRADE)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(now.minusDays(40))
                .requestedAt(now.minusDays(50))
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED))
                .thenReturn(Optional.of(dueChange))
                .thenReturn(Optional.empty());
        when(changeRepository.findByIdForUpdate("chg-due-old")).thenReturn(Optional.of(dueChange));
        when(billingOrderRepository.findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
                tenantId, BillingOrderStatus.PROCESSING)).thenReturn(Optional.empty());
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "ESSENTIAL", 1, SubscriptionStatus.EXPIRED, SubscriptionAccessMode.EXPIRED_RECOVERY, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        service.liftSuspension(tenantId, "Long suspension lifted", superAdmin);

        assertThat(sub.getCurrentPlanVersion().getPlan().getCode()).isEqualTo("ESSENTIAL");
        assertThat(sub.getCurrentPeriodStart()).isEqualTo(dueChange.getEffectiveAt());
        // Must be EXPIRED, NOT forced ACTIVE, because the new 1-month period already ended
        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(dueChange.getStatus()).isEqualTo(SubscriptionChangeStatus.APPLIED);
    }

    @Test
    void liftSuspension_fulfillsDeferredProcessingOrderExactlyOnce() {
        String tenantId = "t-deferred-order";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion essential = planVersion("ESSENTIAL", "Essential", 1);
        TenantSubscription sub = subscription(tenantId, essential, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.ACTIVE, null, now.plusDays(5));

        BillingOrder order = BillingOrder.builder()
                .id("ord-1")
                .tenant(sub.getTenant())
                .tenantSubscription(sub)
                .requestedByUserId("owner-1")
                .planCodeSnapshot("EXPERT")
                .billingCycle(BillingCycle.MONTHLY)
                .renewEarly(false)
                .applyImmediately(true)
                .status(BillingOrderStatus.PROCESSING)
                .build();
        PaymentTransaction tx = PaymentTransaction.builder()
                .id("tx-1")
                .billingOrder(order)
                .status(PaymentTransactionStatus.SUCCEEDED)
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(billingOrderRepository.findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
                tenantId, BillingOrderStatus.PROCESSING)).thenReturn(Optional.of(order));
        when(billingOrderRepository.findByIdForUpdate("ord-1")).thenReturn(Optional.of(order));
        when(paymentTransactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("ord-1"))
                .thenReturn(Optional.of(tx));
        when(subscriptionService.tryFulfillPaidOrderChange(
                eq(tenantId), eq("owner-1"), any(SubscriptionChangePreviewRequest.class)))
                .thenReturn(SubscriptionService.FulfillmentOutcome.APPLIED);
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        service.liftSuspension(tenantId, "Payment verified, lifting suspension", superAdmin);

        // Verify Lift + Audit completes BEFORE deferred BillingOrder is touched in its separate post-commit TX
        InOrder phaseOrder = inOrder(adminAuditRecorder, billingOrderRepository);
        phaseOrder.verify(adminAuditRecorder).record(
                eq(superAdmin), eq(TenantAdminAction.LIFT_SUBSCRIPTION_SUSPENSION),
                eq(tenantId), any(), any(), eq("Payment verified, lifting suspension"));
        phaseOrder.verify(billingOrderRepository).findByIdForUpdate("ord-1");

        verify(subscriptionService, times(1)).tryFulfillPaidOrderChange(
                eq(tenantId), eq("owner-1"), any(SubscriptionChangePreviewRequest.class));
        assertThat(order.getStatus()).isEqualTo(BillingOrderStatus.PAID);
        assertThat(order.getFulfilledAt()).isNotNull();
        verify(billingOrderRepository).save(order);
    }

    @Test
    void liftSuspension_stillSucceedsAndMarksOrderNeedsReview_whenDeferredOrderConflicts() {
        String tenantId = "t-conflict-order";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.ACTIVE, null, now.plusDays(15));

        BillingOrder conflictingOrder = BillingOrder.builder()
                .id("ord-conflict")
                .tenant(sub.getTenant())
                .tenantSubscription(sub)
                .requestedByUserId("owner-1")
                .planCodeSnapshot("EXPERT")
                .billingCycle(BillingCycle.MONTHLY)
                .renewEarly(false)
                .applyImmediately(true)
                .status(BillingOrderStatus.PROCESSING)
                .build();
        PaymentTransaction tx = PaymentTransaction.builder()
                .id("tx-conflict")
                .billingOrder(conflictingOrder)
                .status(PaymentTransactionStatus.SUCCEEDED)
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(billingOrderRepository.findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
                tenantId, BillingOrderStatus.PROCESSING)).thenReturn(Optional.of(conflictingOrder));
        when(billingOrderRepository.findByIdForUpdate("ord-conflict")).thenReturn(Optional.of(conflictingOrder));
        when(paymentTransactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("ord-conflict"))
                .thenReturn(Optional.of(tx));
        when(subscriptionService.tryFulfillPaidOrderChange(
                eq(tenantId), eq("owner-1"), any(SubscriptionChangePreviewRequest.class)))
                .thenThrow(new org.springframework.web.server.ResponseStatusException(
                        org.springframework.http.HttpStatus.CONFLICT, "PLAN_ALREADY_ACTIVE"));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        var response = service.liftSuspension(tenantId, "Lifting despite conflicting order", superAdmin);

        // Lift succeeded & committed ACTIVE
        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(response.effectiveStatus()).isEqualTo("ACTIVE");
        verify(adminAuditRecorder).record(
                eq(superAdmin), eq(TenantAdminAction.LIFT_SUBSCRIPTION_SUSPENSION),
                eq(tenantId), any(), any(), eq("Lifting despite conflicting order"));
        // Conflicting order moved to NEEDS_REVIEW without marking PAID
        assertThat(conflictingOrder.getStatus()).isEqualTo(BillingOrderStatus.NEEDS_REVIEW);
        assertThat(conflictingOrder.getFulfilledAt()).isNull();
        assertThat(conflictingOrder.getPublicErrorCode()).isEqualTo("LIFT_FULFILLMENT_CONFLICT");
    }

    @Test
    void liftSuspension_stillReturnsSuccess_whenPostCommitReconciliationThrows() {
        String tenantId = "t-post-lift-err";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.SUSPENDED,
                SubscriptionStatus.ACTIVE, null, now.plusDays(15));

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(billingOrderRepository.findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
                tenantId, BillingOrderStatus.PROCESSING)).thenThrow(new RuntimeException("Transient DB error"));
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        var response = service.liftSuspension(tenantId, "Lifting despite transient order lookup error", superAdmin);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.ACTIVE);
        assertThat(response.effectiveStatus()).isEqualTo("ACTIVE");
    }

    @Test
    void resolveReviewOrder_marksRefundedAndRecordsAudit() {
        String tenantId = "t-resolve-refund";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.ACTIVE,
                null, null, now.plusDays(20));
        BillingOrder reviewOrder = BillingOrder.builder()
                .id("ord-review-1")
                .tenant(sub.getTenant())
                .tenantSubscription(sub)
                .status(BillingOrderStatus.NEEDS_REVIEW)
                .paidAt(now.minusDays(1))
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(billingOrderRepository.findByIdForUpdate("ord-review-1")).thenReturn(Optional.of(reviewOrder));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        service.resolveReviewOrder(
                tenantId,
                "ord-review-1",
                new iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest(
                        iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest.Resolution.RECORD_EXTERNAL_REFUND,
                        "Refunded via bank transfer",
                        "BANK-REF-20261213-991"),
                superAdmin);

        assertThat(reviewOrder.getStatus()).isEqualTo(BillingOrderStatus.REFUNDED);
        assertThat(reviewOrder.getInternalDiagnostic()).contains("BANK-REF-20261213-991");
        verify(billingOrderRepository).save(reviewOrder);
        verify(adminAuditRecorder).record(
                eq(superAdmin),
                eq(TenantAdminAction.RESOLVE_BILLING_ORDER_REVIEW),
                eq(tenantId),
                any(),
                org.mockito.ArgumentMatchers.contains("refundRef=BANK-REF-20261213-991"),
                eq("Refunded via bank transfer"));
    }

    @Test
    void resolveReviewOrder_requiresRefundReference_whenRecordingExternalRefund() {
        String tenantId = "t-resolve-missing-ref";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.ACTIVE,
                null, null, now.plusDays(20));
        BillingOrder reviewOrder = BillingOrder.builder()
                .id("ord-review-missing-ref")
                .tenant(sub.getTenant())
                .tenantSubscription(sub)
                .status(BillingOrderStatus.NEEDS_REVIEW)
                .paidAt(now.minusDays(1))
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(billingOrderRepository.findByIdForUpdate("ord-review-missing-ref")).thenReturn(Optional.of(reviewOrder));

        assertThatThrownBy(() -> service.resolveReviewOrder(
                tenantId,
                "ord-review-missing-ref",
                new iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest(
                        iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest.Resolution.RECORD_EXTERNAL_REFUND,
                        "Refunded",
                        "   "),
                superAdmin))
                .isInstanceOf(org.springframework.web.server.ResponseStatusException.class)
                .hasMessageContaining("refundReference is required");
        verify(billingOrderRepository, never()).save(any());
    }

    @Test
    void resolveReviewOrder_retriesFulfillmentAndMarksPaid() {
        String tenantId = "t-resolve-retry";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        PlanVersion expert = planVersion("EXPERT", "Expert", 1);
        TenantSubscription sub = subscription(tenantId, expert, SubscriptionStatus.ACTIVE,
                null, null, now.plusDays(20));
        BillingOrder reviewOrder = BillingOrder.builder()
                .id("ord-review-2")
                .tenant(sub.getTenant())
                .tenantSubscription(sub)
                .requestedByUserId("owner-1")
                .planCodeSnapshot("EXPERT")
                .billingCycle(BillingCycle.MONTHLY)
                .renewEarly(true)
                .applyImmediately(false)
                .status(BillingOrderStatus.NEEDS_REVIEW)
                .paidAt(now.minusDays(1))
                .build();
        PaymentTransaction tx = PaymentTransaction.builder()
                .id("tx-2")
                .billingOrder(reviewOrder)
                .status(PaymentTransactionStatus.SUCCEEDED)
                .build();

        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(billingOrderRepository.findByIdForUpdate("ord-review-2")).thenReturn(Optional.of(reviewOrder));
        when(paymentTransactionRepository.findFirstByBillingOrderIdOrderByAttemptNumberDesc("ord-review-2"))
                .thenReturn(Optional.of(tx));
        when(subscriptionService.tryFulfillPaidOrderChange(
                eq(tenantId), eq("owner-1"), any(SubscriptionChangePreviewRequest.class)))
                .thenReturn(SubscriptionService.FulfillmentOutcome.APPLIED);
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                "EXPERT", 1, SubscriptionStatus.ACTIVE, SubscriptionAccessMode.FULL, Map.of(), Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());

        service.resolveReviewOrder(
                tenantId,
                "ord-review-2",
                new iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest(
                        iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest.Resolution.RETRY_FULFILLMENT,
                        "Re-applied paid order after conflict cleared",
                        null),
                superAdmin);

        assertThat(reviewOrder.getStatus()).isEqualTo(BillingOrderStatus.PAID);
        assertThat(reviewOrder.getFulfilledAt()).isNotNull();
        verify(billingOrderRepository).save(reviewOrder);
        verify(adminAuditRecorder).record(
                eq(superAdmin),
                eq(TenantAdminAction.RESOLVE_BILLING_ORDER_REVIEW),
                eq(tenantId),
                any(),
                any(),
                eq("Re-applied paid order after conflict cleared"));
    }

    @Test
    void liftSuspension_marksTrialConsumedAt_whenTrialExpiredWhileSuspended() {
        String tenantId = "t-trial-expired-suspend";
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime trialEndedAt = now.minusDays(3);
        TenantSubscription sub = subscription(tenantId, planVersion("ESSENTIAL", "Essential", 1),
                SubscriptionStatus.SUSPENDED, SubscriptionStatus.TRIAL, trialEndedAt, trialEndedAt);

        stubLiftCommon(tenantId, sub, SubscriptionStatus.EXPIRED, SubscriptionAccessMode.EXPIRED_RECOVERY);

        service.liftSuspension(tenantId, "Lifting after trial ended", superAdmin);

        assertThat(sub.getStatus()).isEqualTo(SubscriptionStatus.EXPIRED);
        assertThat(sub.getTrialConsumedAt()).isEqualTo(trialEndedAt);
    }

    private void stubLiftCommon(
            String tenantId,
            TenantSubscription sub,
            SubscriptionStatus expectedStatus,
            SubscriptionAccessMode expectedMode) {
        when(tenantRepository.existsById(tenantId)).thenReturn(true);
        when(subscriptionRepository.findByTenantIdForUpdate(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.findByTenantId(tenantId)).thenReturn(Optional.of(sub));
        when(subscriptionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)).thenReturn(Optional.empty());
        when(billingOrderRepository.findFirstByTenantIdAndStatusOrderByCreatedAtAsc(
                tenantId, BillingOrderStatus.PROCESSING)).thenReturn(Optional.empty());
        when(entitlementService.resolve(tenantId)).thenReturn(new ResolvedEntitlements(
                sub.getCurrentPlanVersion().getPlan().getCode(),
                1,
                expectedStatus,
                expectedMode,
                Map.of(),
                Map.of()));
        when(quotaValidator.collectSummaryUsage(tenantId)).thenReturn(Map.of());
    }

    private TenantSubscription subscription(
            String tenantId,
            PlanVersion version,
            SubscriptionStatus status,
            SubscriptionStatus suspendedFrom,
            LocalDateTime trialEndsAt,
            LocalDateTime periodEnd) {
        Tenant tenant = Tenant.builder().id(tenantId).name("Test Workspace").build();
        return TenantSubscription.builder()
                .id("sub-" + tenantId)
                .tenant(tenant)
                .currentPlanVersion(version)
                .status(status)
                .suspendedFromStatus(suspendedFrom)
                .billingCycle(status == SubscriptionStatus.TRIAL ? null : BillingCycle.MONTHLY)
                .trialEndsAt(trialEndsAt)
                .currentPeriodEnd(periodEnd)
                .build();
    }

    private PlanVersion planVersion(String code, String name, int version) {
        SubscriptionPlan plan = SubscriptionPlan.builder()
                .id("plan-" + code)
                .code(code)
                .name(name)
                .build();
        return PlanVersion.builder()
                .id("ver-" + code + "-" + version)
                .plan(plan)
                .versionNumber(version)
                .build();
    }
}
