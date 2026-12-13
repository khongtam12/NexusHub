package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.request.AdminResolveReviewOrderRequest;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantSubscriptionResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangeResponse;
import iuh.fit.workspaceservice.model.billing.BillingCycle;
import iuh.fit.workspaceservice.model.billing.BillingOrder;
import iuh.fit.workspaceservice.model.billing.BillingOrderStatus;
import iuh.fit.workspaceservice.model.billing.PaymentTransaction;
import iuh.fit.workspaceservice.model.billing.PaymentTransactionStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.BillingOrderRepository;
import iuh.fit.workspaceservice.repository.billing.PaymentTransactionRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminSubscriptionService {

    private record QuotaMeta(String key, String label, String unit) {
    }

    private static final List<QuotaMeta> DISPLAY_QUOTAS = List.of(
            new QuotaMeta("MAX_AGENTS", "Active teammates", "teammates"),
            new QuotaMeta("MAX_BRANDS", "Brands", "brands"),
            new QuotaMeta("MAX_TEAM_INBOXES", "Team inboxes", "inboxes"),
            new QuotaMeta("MAX_CHANNELS", "Connected channels", "channels"),
            new QuotaMeta("MAX_KB_SIZE_MB", "Knowledge storage", "MB"));

    private final TenantRepository tenantRepository;
    private final TenantSubscriptionRepository subscriptionRepository;
    private final SubscriptionChangeRepository changeRepository;
    private final BillingOrderRepository billingOrderRepository;
    private final PaymentTransactionRepository paymentTransactionRepository;
    private final EntitlementService entitlementService;
    private final PlanDowngradeQuotaValidator quotaValidator;
    private final SubscriptionService subscriptionService;
    private final AdminAuditRecorder adminAuditRecorder;
    private final TransactionTemplate transactionTemplate;

    @Transactional(readOnly = true)
    public AdminTenantSubscriptionResponse getSubscription(String tenantId) {
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        Optional<TenantSubscription> optionalSubscription = subscriptionRepository.findByTenantId(tenantId);
        if (optionalSubscription.isEmpty()) {
            return AdminTenantSubscriptionResponse.notConfigured(tenantId);
        }

        TenantSubscription subscription = optionalSubscription.get();
        return buildSnapshot(tenantId, subscription);
    }

    @Transactional
    public AdminTenantSubscriptionResponse suspendSubscription(
            String tenantId, String reason, AdminActor actor) {
        String trimmedReason = requireReason(reason);
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        TenantSubscription subscription = subscriptionRepository.findByTenantIdForUpdate(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND: Workspace has no subscription configured"));

        if (subscription.getStatus() == SubscriptionStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "SUBSCRIPTION_ALREADY_SUSPENDED: Workspace subscription is already suspended");
        }

        String before = auditSnapshot(subscription);
        subscription.setSuspendedFromStatus(subscription.getStatus());
        subscription.setStatus(SubscriptionStatus.SUSPENDED);
        TenantSubscription saved = subscriptionRepository.save(subscription);
        String after = auditSnapshot(saved);

        adminAuditRecorder.record(
                actor,
                TenantAdminAction.SUSPEND_SUBSCRIPTION,
                tenantId,
                before,
                after,
                trimmedReason);

        subscriptionService.publishEntitlementChanged(tenantId);
        return buildSnapshot(tenantId, saved);
    }

    public AdminTenantSubscriptionResponse liftSuspension(
            String tenantId, String reason, AdminActor actor) {
        String trimmedReason = requireReason(reason);
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        executeInTransaction(TransactionDefinition.PROPAGATION_REQUIRED, () -> {
            liftSuspensionCore(tenantId, trimmedReason, actor, now);
            return null;
        });

        reconcileDeferredProcessingOrderAfterLift(tenantId, now);

        return getSubscription(tenantId);
    }

    @Transactional
    public AdminTenantSubscriptionResponse resolveReviewOrder(
            String tenantId,
            String orderId,
            AdminResolveReviewOrderRequest request,
            AdminActor actor) {
        if (request == null || request.resolution() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Resolution is required");
        }
        String trimmedReason = requireReason(request.reason());
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        BillingOrder order = billingOrderRepository.findByIdForUpdate(orderId)
                .filter(o -> o.getTenant() != null && tenantId.equals(o.getTenant().getId()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Billing order not found"));

        if (order.getStatus() != BillingOrderStatus.NEEDS_REVIEW) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "ORDER_NOT_IN_REVIEW: Only NEEDS_REVIEW billing orders can be resolved here");
        }

        String before = "orderId=" + order.getId()
                + ",status=" + order.getStatus()
                + ",paidAt=" + order.getPaidAt()
                + ",fulfilledAt=" + order.getFulfilledAt();

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String normalizedRefundRef = null;
        if (request.resolution() == AdminResolveReviewOrderRequest.Resolution.RECORD_EXTERNAL_REFUND) {
            if (request.refundReference() == null || request.refundReference().trim().isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "refundReference is required when recording an external refund");
            }
            normalizedRefundRef = request.refundReference().trim();
            order.setStatus(BillingOrderStatus.REFUNDED);
            order.setFulfillmentError(null);
            order.setPublicErrorCode(null);
            order.setInternalDiagnostic("External refund recorded by Super Admin (ref=" + normalizedRefundRef + ")");
            billingOrderRepository.save(order);
        } else {
            PaymentTransaction payment = paymentTransactionRepository
                    .findFirstByBillingOrderIdOrderByAttemptNumberDesc(order.getId())
                    .orElse(null);
            if (payment == null || payment.getStatus() != PaymentTransactionStatus.SUCCEEDED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "PAYMENT_CONFIRMATION_MISSING: Cannot apply plan without a succeeded payment transaction");
            }
            SubscriptionService.FulfillmentOutcome outcome = subscriptionService.tryFulfillPaidOrderChange(
                    tenantId,
                    order.getRequestedByUserId(),
                    new SubscriptionChangePreviewRequest(
                            order.getPlanCodeSnapshot(),
                            order.getBillingCycle(),
                            order.isRenewEarly(),
                            order.isApplyImmediately()));
            if (outcome == SubscriptionService.FulfillmentOutcome.DEFERRED_SUSPENDED) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "SUBSCRIPTION_SUSPENDED: Lift suspension before retrying fulfillment");
            }
            order.setStatus(BillingOrderStatus.PAID);
            order.setFulfilledAt(now);
            order.setFulfillmentError(null);
            order.setPublicErrorCode(null);
            order.setInternalDiagnostic(null);
            billingOrderRepository.save(order);
        }

        String after = "orderId=" + order.getId()
                + ",status=" + order.getStatus()
                + ",resolution=" + request.resolution()
                + (normalizedRefundRef != null ? ",refundRef=" + normalizedRefundRef : "")
                + ",fulfilledAt=" + order.getFulfilledAt();
        adminAuditRecorder.record(
                actor,
                TenantAdminAction.RESOLVE_BILLING_ORDER_REVIEW,
                tenantId,
                before,
                after,
                trimmedReason);

        return getSubscription(tenantId);
    }

    private void liftSuspensionCore(
            String tenantId, String trimmedReason, AdminActor actor, LocalDateTime now) {
        if (!tenantRepository.existsById(tenantId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
        }

        SubscriptionChange lockedDueChange = changeRepository
                .findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                        tenantId, SubscriptionChangeStatus.SCHEDULED)
                .filter(candidate -> candidate.getEffectiveAt() != null && !candidate.getEffectiveAt().isAfter(now))
                .flatMap(candidate -> changeRepository.findByIdForUpdate(candidate.getId()))
                .filter(c -> c.getStatus() == SubscriptionChangeStatus.SCHEDULED
                        && c.getEffectiveAt() != null
                        && !c.getEffectiveAt().isAfter(now))
                .orElse(null);

        TenantSubscription subscription = subscriptionRepository.findByTenantIdForUpdate(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND: Workspace has no subscription configured"));

        if (subscription.getStatus() != SubscriptionStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "SUBSCRIPTION_NOT_SUSPENDED: Workspace subscription is not suspended");
        }

        String before = auditSnapshot(subscription);
        SubscriptionStatus previousStatus = subscription.getSuspendedFromStatus();

        SubscriptionStatus restoredStatus = resolveRestoredStatus(subscription, now);
        subscription.setStatus(restoredStatus);
        subscription.setSuspendedFromStatus(null);

        if (previousStatus == SubscriptionStatus.TRIAL
                && restoredStatus == SubscriptionStatus.EXPIRED
                && subscription.getTrialConsumedAt() == null) {
            subscription.setTrialConsumedAt(
                    subscription.getTrialEndsAt() != null ? subscription.getTrialEndsAt() : now);
        }
        TenantSubscription saved = subscriptionRepository.save(subscription);

        if (lockedDueChange != null) {
            saved = applyLockedDueScheduledChange(saved, lockedDueChange, now);
        }

        String after = auditSnapshot(saved);
        adminAuditRecorder.record(
                actor,
                TenantAdminAction.LIFT_SUBSCRIPTION_SUSPENSION,
                tenantId,
                before,
                after,
                trimmedReason);

        subscriptionService.publishEntitlementChanged(tenantId);
    }

    private void reconcileDeferredProcessingOrderAfterLift(String tenantId, LocalDateTime now) {
        String orderId = null;
        try {
            Optional<BillingOrder> candidateOpt = billingOrderRepository
                    .findFirstByTenantIdAndStatusOrderByCreatedAtAsc(tenantId, BillingOrderStatus.PROCESSING);
            if (candidateOpt.isEmpty()) {
                return;
            }
            orderId = candidateOpt.get().getId();
            final String targetOrderId = orderId;
            executeInTransaction(TransactionDefinition.PROPAGATION_REQUIRES_NEW, () -> {
                BillingOrder order = billingOrderRepository.findByIdForUpdate(targetOrderId).orElse(null);
                if (order == null
                        || order.getStatus() != BillingOrderStatus.PROCESSING
                        || order.getFulfilledAt() != null) {
                    return null;
                }
                PaymentTransaction payment = paymentTransactionRepository
                        .findFirstByBillingOrderIdOrderByAttemptNumberDesc(order.getId())
                        .orElse(null);
                if (payment == null || payment.getStatus() != PaymentTransactionStatus.SUCCEEDED) {
                    return null;
                }

                SubscriptionService.FulfillmentOutcome outcome = subscriptionService.tryFulfillPaidOrderChange(
                        tenantId,
                        order.getRequestedByUserId(),
                        new SubscriptionChangePreviewRequest(
                                order.getPlanCodeSnapshot(),
                                order.getBillingCycle(),
                                order.isRenewEarly(),
                                order.isApplyImmediately()));
                if (outcome != SubscriptionService.FulfillmentOutcome.APPLIED) {
                    return null;
                }

                order.setStatus(BillingOrderStatus.PAID);
                order.setFulfilledAt(now);
                order.setFulfillmentError(null);
                order.setPublicErrorCode(null);
                order.setInternalDiagnostic(null);
                billingOrderRepository.save(order);
                return null;
            });
        } catch (ResponseStatusException conflict) {
            log.warn("Deferred paid order {} conflicted after lifting suspension for tenant {}: {}",
                    orderId, tenantId, conflict.getReason());
            if (orderId != null) {
                markDeferredOrderNeedsReview(orderId, conflict.getReason());
            }
        } catch (RuntimeException ex) {
            // Lift transaction already committed; log and leave recovery to background job
            // instead of returning a misleading 5xx to the Admin caller.
            log.error("Post-lift deferred order reconciliation failed orderId={} tenantId={}",
                    orderId, tenantId, ex);
        }
    }

    private void markDeferredOrderNeedsReview(String orderId, String diagnostic) {
        try {
            executeInTransaction(TransactionDefinition.PROPAGATION_REQUIRES_NEW, () -> {
                BillingOrder order = billingOrderRepository.findByIdForUpdate(orderId).orElse(null);
                if (order == null || order.getStatus() != BillingOrderStatus.PROCESSING
                        || order.getFulfilledAt() != null) {
                    return null;
                }
                order.setStatus(BillingOrderStatus.NEEDS_REVIEW);
                order.setPublicErrorCode("LIFT_FULFILLMENT_CONFLICT");
                order.setFulfillmentError(
                        "Payment was received, but could not be applied automatically after lifting suspension; requires manual review.");
                order.setInternalDiagnostic(diagnostic != null && diagnostic.length() > 500
                        ? diagnostic.substring(0, 500)
                        : diagnostic);
                billingOrderRepository.save(order);
                return null;
            });
        } catch (RuntimeException ex) {
            log.error("Failed to mark conflicting deferred order {} as NEEDS_REVIEW; Lift remains committed",
                    orderId, ex);
        }
    }

    private <T> T executeInTransaction(int propagationBehavior, java.util.function.Supplier<T> action) {
        if (transactionTemplate == null || transactionTemplate.getTransactionManager() == null) {
            return action.get();
        }
        TransactionTemplate tx = new TransactionTemplate(transactionTemplate.getTransactionManager());
        tx.setPropagationBehavior(propagationBehavior);
        return tx.execute(status -> action.get());
    }

    private TenantSubscription applyLockedDueScheduledChange(
            TenantSubscription subscription, SubscriptionChange change, LocalDateTime now) {
        LocalDateTime periodStart = change.getEffectiveAt();
        BillingCycle cycle = change.getTargetBillingCycle();
        LocalDateTime periodEnd = cycle == BillingCycle.ANNUAL
                ? periodStart.plusYears(1)
                : periodStart.plusMonths(1);

        subscription.setCurrentPlanVersion(change.getTargetPlanVersion());
        subscription.setScheduledPlanVersion(null);
        subscription.setBillingCycle(cycle);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCurrentPeriodStart(periodStart);
        subscription.setCurrentPeriodEnd(periodEnd);
        subscription.setStatus(periodEnd.isAfter(now) ? SubscriptionStatus.ACTIVE : SubscriptionStatus.EXPIRED);
        TenantSubscription saved = subscriptionRepository.save(subscription);

        change.setStatus(SubscriptionChangeStatus.APPLIED);
        change.setFailureReason(null);
        changeRepository.save(change);
        return saved;
    }

    static SubscriptionStatus resolveRestoredStatus(TenantSubscription subscription, LocalDateTime now) {
        SubscriptionStatus previous = subscription.getSuspendedFromStatus();
        if (previous == null) {
            return SubscriptionStatus.EXPIRED;
        }
        return switch (previous) {
            case TRIAL -> subscription.getTrialEndsAt() != null && subscription.getTrialEndsAt().isAfter(now)
                    ? SubscriptionStatus.TRIAL
                    : SubscriptionStatus.EXPIRED;
            case ACTIVE -> subscription.getCurrentPeriodEnd() != null && subscription.getCurrentPeriodEnd().isAfter(now)
                    ? SubscriptionStatus.ACTIVE
                    : SubscriptionStatus.EXPIRED;
            case PAST_DUE -> subscription.getCurrentPeriodEnd() != null
                    && subscription.getCurrentPeriodEnd().plusDays(EntitlementService.PAST_DUE_GRACE_DAYS).isAfter(now)
                            ? SubscriptionStatus.PAST_DUE
                            : SubscriptionStatus.EXPIRED;
            case CANCELED ->
                subscription.getCurrentPeriodEnd() != null && subscription.getCurrentPeriodEnd().isAfter(now)
                        ? SubscriptionStatus.CANCELED
                        : SubscriptionStatus.EXPIRED;
            case EXPIRED, SUSPENDED -> SubscriptionStatus.EXPIRED;
        };
    }

    private AdminTenantSubscriptionResponse buildSnapshot(String tenantId, TenantSubscription subscription) {
        ResolvedEntitlements resolved = entitlementService.resolve(tenantId);
        SubscriptionAccessMode accessMode = resolved.accessMode();
        String effectiveStatus = resolveEffectiveStatus(subscription.getStatus(), accessMode);

        SubscriptionChange scheduledEntity = changeRepository
                .findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                        tenantId, SubscriptionChangeStatus.SCHEDULED)
                .orElse(null);
        SubscriptionChangeResponse scheduledChange = scheduledEntity == null ? null : toChangeResponse(scheduledEntity);

        String scheduledPlanCode = scheduledEntity != null && scheduledEntity.getTargetPlanVersion() != null
                ? scheduledEntity.getTargetPlanVersion().getPlan().getCode()
                : (subscription.getScheduledPlanVersion() != null
                        ? subscription.getScheduledPlanVersion().getPlan().getCode()
                        : null);

        var version = subscription.getCurrentPlanVersion();
        var overview = new AdminTenantSubscriptionResponse.Overview(
                subscription.getId(),
                tenantId,
                version.getPlan().getCode(),
                version.getPlan().getName(),
                version.getVersionNumber(),
                subscription.getStatus().name(),
                effectiveStatus,
                subscription.getSuspendedFromStatus() != null ? subscription.getSuspendedFromStatus().name() : null,
                subscription.getBillingCycle(),
                subscription.getTrialStartedAt(),
                subscription.getTrialEndsAt(),
                subscription.getTrialConsumedAt(),
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                subscription.isCancelAtPeriodEnd(),
                scheduledPlanCode);

        Map<String, Long> usageMap = quotaValidator.collectSummaryUsage(tenantId);
        List<AdminTenantSubscriptionResponse.QuotaItem> quotaItems = new ArrayList<>();
        for (QuotaMeta meta : DISPLAY_QUOTAS) {
            ResolvedEntitlements.QuotaValue quotaValue = resolved.quotas().get(meta.key());
            boolean unlimited = quotaValue != null && quotaValue.unlimited();
            Long limit = quotaValue != null ? quotaValue.limit() : null;
            boolean available = usageMap.containsKey(meta.key());
            Long used = available ? usageMap.get(meta.key()) : null;
            boolean exceeded = available && !unlimited && limit != null && used != null && used > limit;
            quotaItems.add(new AdminTenantSubscriptionResponse.QuotaItem(
                    meta.key(),
                    meta.label(),
                    meta.unit(),
                    used,
                    limit,
                    unlimited,
                    available,
                    exceeded));
        }

        return new AdminTenantSubscriptionResponse(
                true,
                tenantId,
                effectiveStatus,
                accessMode.name(),
                overview,
                scheduledChange,
                quotaItems);
    }

    private String requireReason(String reason) {
        if (reason == null || reason.trim().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Reason is required");
        }
        return reason.trim();
    }

    private String auditSnapshot(TenantSubscription subscription) {
        String planCode = subscription.getCurrentPlanVersion() != null
                && subscription.getCurrentPlanVersion().getPlan() != null
                        ? subscription.getCurrentPlanVersion().getPlan().getCode()
                        : "UNKNOWN";
        return "plan=" + planCode
                + ",status=" + subscription.getStatus()
                + ",suspendedFrom=" + subscription.getSuspendedFromStatus()
                + ",periodEnd=" + subscription.getCurrentPeriodEnd()
                + ",trialEndsAt=" + subscription.getTrialEndsAt();
    }

    private String resolveEffectiveStatus(SubscriptionStatus storedStatus, SubscriptionAccessMode accessMode) {
        if (accessMode == SubscriptionAccessMode.EXPIRED_RECOVERY
                && storedStatus != SubscriptionStatus.EXPIRED
                && storedStatus != SubscriptionStatus.CANCELED) {
            return SubscriptionStatus.EXPIRED.name();
        }
        return storedStatus.name();
    }

    private SubscriptionChangeResponse toChangeResponse(SubscriptionChange change) {
        var target = change.getTargetPlanVersion();
        return new SubscriptionChangeResponse(
                change.getId(),
                target.getPlan().getCode(),
                target.getVersionNumber(),
                change.getTargetBillingCycle(),
                change.getChangeType(),
                change.getStatus(),
                change.getEffectiveAt(),
                change.getRequestedByUserId(),
                change.getRequestedAt());
    }
}