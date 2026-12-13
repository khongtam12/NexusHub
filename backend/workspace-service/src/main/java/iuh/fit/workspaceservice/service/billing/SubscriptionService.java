package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.SubscriptionChangePreviewRequest;
import iuh.fit.workspaceservice.dto.response.QuotaViolation;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangePreviewResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangeResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionOverviewResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionSummaryResponse;
import iuh.fit.workspaceservice.config.SubscriptionEventsConfig;
import iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.billing.*;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanPriceRepository;
import iuh.fit.workspaceservice.repository.billing.PlanVersionRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.Instant;

@Service
@RequiredArgsConstructor
@Slf4j
public class SubscriptionService {
    public static final String DEFAULT_TRIAL_PLAN = "ESSENTIAL";
    public static final int DEFAULT_TRIAL_DAYS = 14;

    private final TenantSubscriptionRepository subscriptionRepository;
    private final PlanVersionRepository versionRepository;
    private final TenantRepository tenantRepository;
    private final BrandRepository brandRepository;
    private final MembershipClient membershipClient;
    private final EntitlementService entitlementService;
    private final SubscriptionChangeRepository changeRepository;
    private final RabbitTemplate rabbitTemplate;
    private final PlanDowngradeQuotaValidator quotaValidator;
    private final PlanPriceRepository planPriceRepository;

    @Transactional
    public TenantSubscription startDefaultTrial(Tenant tenant) {
        return subscriptionRepository.findByTenantId(tenant.getId()).orElseGet(() -> {
            PlanVersion version = publishedVersion(DEFAULT_TRIAL_PLAN);
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            TenantSubscription subscription = subscriptionRepository.save(TenantSubscription.builder()
                    .tenant(tenant).currentPlanVersion(version).status(SubscriptionStatus.TRIAL)
                    .trialStartedAt(now).trialEndsAt(now.plusDays(DEFAULT_TRIAL_DAYS)).currentPeriodStart(now)
                    .currentPeriodEnd(now.plusDays(DEFAULT_TRIAL_DAYS)).build());
            return subscription;
        });
    }

    @Transactional
    public SubscriptionOverviewResponse getOverview(String tenantId) {
        return toOverview(ensureSubscription(tenantId));
    }

    @Transactional
    public SubscriptionSummaryResponse getSummary(String tenantId) {
        SubscriptionOverviewResponse overview = toOverview(ensureSubscription(tenantId));
        SubscriptionChangeResponse scheduled = getScheduledChange(tenantId).orElse(null);
        Map<String, Long> usage = quotaValidator.collectSummaryUsage(tenantId);
        return new SubscriptionSummaryResponse(overview, scheduled, usage);
    }

    @Transactional
    public SubscriptionChangePreviewResponse previewChange(String tenantId, SubscriptionChangePreviewRequest request) {
        return previewChangeInternal(tenantId, request, true);
    }

    private SubscriptionChangePreviewResponse previewChangeInternal(
            String tenantId, SubscriptionChangePreviewRequest request, boolean checkQuotas) {
        if (request == null || request.targetPlanCode() == null || request.targetPlanCode().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "targetPlanCode is required");
        }
        TenantSubscription subscription = ensureSubscription(tenantId);
        PlanVersion current = subscription.getCurrentPlanVersion();
        PlanVersion target = publishedVersion(request.targetPlanCode());
        SubscriptionChangePreviewResponse preview = evaluatePreviewChange(
                tenantId, subscription, current, target, request, checkQuotas);
        if (!preview.checkoutRequired()) {
            return preview;
        }
        return preview.withPricing(resolvePreviewPricing(target, preview.billingCycle()));
    }

    private SubscriptionChangePreviewResponse.Pricing resolvePreviewPricing(
            PlanVersion target, BillingCycle cycle) {
        if (planPriceRepository == null || target == null || cycle == null) {
            return null;
        }
        return planPriceRepository
                .findByPlanVersionIdAndBillingCycleAndCurrencyIgnoreCaseAndActiveTrue(
                        target.getId(), cycle, "VND")
                .map(price -> {
                    PlanPriceCalculator.PriceBreakdown breakdown = PlanPriceCalculator.calculate(price);
                    return new SubscriptionChangePreviewResponse.Pricing(
                            price.getCurrency(),
                            breakdown.subtotalMinor(),
                            breakdown.discountPercent(),
                            breakdown.discountMinor(),
                            breakdown.taxPercent(),
                            breakdown.taxMinor(),
                            breakdown.totalMinor());
                })
                .orElse(null);
    }

    private SubscriptionChangePreviewResponse evaluatePreviewChange(
            String tenantId,
            TenantSubscription subscription,
            PlanVersion current,
            PlanVersion target,
            SubscriptionChangePreviewRequest request,
            boolean checkQuotas) {
        boolean samePlan = current.getPlan().getCode().equalsIgnoreCase(target.getPlan().getCode());

        BillingCycle cycle = request.billingCycle() != null
                ? request.billingCycle()
                : subscription.getBillingCycle() != null ? subscription.getBillingCycle() : BillingCycle.MONTHLY;
        SubscriptionStatus status = subscription.getStatus();

        if (status == SubscriptionStatus.TRIAL) {
            return buildQuotaCheckedPreview(tenantId, current, target,
                    "CONVERT_TRIAL_TO_PAID", cycle, true, true,
                    List.of("The workspace trial will not restart after payment"), checkQuotas);
        }

        if (status == SubscriptionStatus.CANCELED || status == SubscriptionStatus.EXPIRED) {
            return buildQuotaCheckedPreview(tenantId, current, target,
                    "REACTIVATE_SUBSCRIPTION", cycle, true, true,
                    List.of("A new paid period starts after payment; no new trial is granted"), checkQuotas);
        }

        if (status == SubscriptionStatus.PAST_DUE) {
            if (!samePlan) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "PAYMENT_RECOVERY_REQUIRED: Resolve the current unpaid subscription before changing plans");
            }
            return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                    "RETRY_PAYMENT", cycle, true, true, List.of("The existing unpaid subscription will be recovered"));
        }

        if (status == SubscriptionStatus.SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "SUBSCRIPTION_SUSPENDED: Contact support before changing this subscription");
        }

        if (samePlan && subscription.isCancelAtPeriodEnd()) {
            return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                    "RESUME_SUBSCRIPTION", cycle, false, true,
                    List.of("The scheduled cancellation will be removed"));
        }

        if (samePlan && subscription.getBillingCycle() != cycle) {
            requireNoScheduledNextPeriod(tenantId);
            return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                    "CHANGE_BILLING_CYCLE", cycle, true, false,
                    List.of("The new billing cycle starts after the current paid period"));
        }

        if (samePlan && request.renewEarly()) {
            requireNoScheduledNextPeriod(tenantId);
            LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
            LocalDateTime renewalStart = subscription.getCurrentPeriodEnd() != null
                    && subscription.getCurrentPeriodEnd().isAfter(now)
                            ? subscription.getCurrentPeriodEnd()
                            : now;
            LocalDateTime renewalEnd = cycle == BillingCycle.ANNUAL
                    ? renewalStart.plusYears(1)
                    : renewalStart.plusMonths(1);
            return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                    "RENEW_EARLY", cycle, true, false,
                    List.of("The current paid period remains unchanged",
                            "The prepaid period will run from " + renewalStart + " UTC to " + renewalEnd + " UTC"));
        }

        if (samePlan) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "PLAN_ALREADY_ACTIVE: This workspace is already using the selected plan and billing cycle; "
                            + "set renewEarly=true to purchase the next period");
        }

        boolean upgrade = target.getPlan().getTierRank() > current.getPlan().getTierRank();
        if (!upgrade) {
            requireNoScheduledNextPeriod(tenantId);
            return buildQuotaCheckedPreview(tenantId, current, target,
                    "DOWNGRADE", cycle, true, false,
                    List.of("Downgrade takes effect at the end of the current billing period",
                            "Once paid and scheduled, new resource creation is capped at the target plan limits"),
                    checkQuotas);
        }

        if (!request.isApplyImmediately()) {
            requireNoScheduledNextPeriod(tenantId);
            return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                    "UPGRADE", cycle, true, false,
                    List.of("Upgrade takes effect at the end of the current billing period",
                            "Your current plan remains active until then without losing remaining paid days"));
        }

        List<String> upgradeWarnings = findScheduledChange(tenantId)
                .map(scheduled -> List.of(
                        "Your existing paid next-period plan ("
                                + scheduled.getTargetPlanVersion().getPlan().getCode()
                                + ") will be shifted to start after the new period ends."))
                .orElse(List.of());
        return new SubscriptionChangePreviewResponse(current.getPlan().getCode(), target.getPlan().getCode(),
                "UPGRADE", cycle, true, true, upgradeWarnings);
    }

    @Transactional
    public SubscriptionOverviewResponse simulateCheckout(
            String tenantId, String requestedByUserId, SubscriptionChangePreviewRequest request) {
        return executeCheckout(tenantId, requestedByUserId, request, true);
    }

    public enum FulfillmentOutcome {
        APPLIED,
        DEFERRED_SUSPENDED
    }

    @Transactional
    public FulfillmentOutcome tryFulfillPaidOrderChange(
            String tenantId, String requestedByUserId, SubscriptionChangePreviewRequest request) {
        Optional<TenantSubscription> locked = subscriptionRepository.findByTenantIdForUpdate(tenantId);
        if (locked.isPresent() && locked.get().getStatus() == SubscriptionStatus.SUSPENDED) {
            return FulfillmentOutcome.DEFERRED_SUSPENDED;
        }
        executeCheckout(tenantId, requestedByUserId, request, false);
        return FulfillmentOutcome.APPLIED;
    }

    @Transactional
    public SubscriptionOverviewResponse fulfillPaidOrderChange(
            String tenantId, String requestedByUserId, SubscriptionChangePreviewRequest request) {
        FulfillmentOutcome outcome = tryFulfillPaidOrderChange(tenantId, requestedByUserId, request);
        if (outcome == FulfillmentOutcome.DEFERRED_SUSPENDED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "SUBSCRIPTION_SUSPENDED: Payment received while subscription is suspended; fulfillment deferred until suspension is lifted");
        }
        return toOverview(ensureSubscription(tenantId));
    }

    private SubscriptionOverviewResponse executeCheckout(
            String tenantId, String requestedByUserId, SubscriptionChangePreviewRequest request,
            boolean enforcePreCheckoutQuota) {
        if (requestedByUserId == null || requestedByUserId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated user is required");
        }

        SubscriptionChangePreviewResponse preview = previewChangeInternal(tenantId, request, enforcePreCheckoutQuota);
        if (enforcePreCheckoutQuota) {
            assertPreviewEligible(preview);
        }
        TenantSubscription subscription = ensureSubscription(tenantId);
        PlanVersion target = publishedVersion(request.targetPlanCode());
        BillingCycle cycle = preview.billingCycle();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        SubscriptionChangeType changeType = mapActionToChangeType(preview.action());

        if (preview.effectiveImmediately()) {
            if (subscription.getStatus() == SubscriptionStatus.TRIAL && subscription.getTrialConsumedAt() == null) {
                subscription.setTrialConsumedAt(now);
            }
            LocalDateTime newPeriodEnd = cycle == BillingCycle.ANNUAL ? now.plusYears(1) : now.plusMonths(1);
            subscription.setCurrentPlanVersion(target);
            subscription.setStatus(SubscriptionStatus.ACTIVE);
            subscription.setBillingCycle(cycle);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setCurrentPeriodStart(now);
            subscription.setCurrentPeriodEnd(newPeriodEnd);

            Optional<SubscriptionChange> existingScheduled = findScheduledChange(tenantId);
            if (existingScheduled.isPresent()) {
                SubscriptionChange scheduled = existingScheduled.get();
                scheduled.setEffectiveAt(newPeriodEnd);
                changeRepository.save(scheduled);
                subscription.setScheduledPlanVersion(scheduled.getTargetPlanVersion());
            } else {
                subscription.setScheduledPlanVersion(null);
            }

            TenantSubscription saved = subscriptionRepository.save(subscription);

            changeRepository.save(SubscriptionChange.builder()
                    .tenantSubscription(saved)
                    .targetPlanVersion(target)
                    .targetBillingCycle(cycle)
                    .changeType(changeType)
                    .status(SubscriptionChangeStatus.APPLIED)
                    .effectiveAt(now)
                    .requestedByUserId(requestedByUserId)
                    .build());

            publishEntitlementChanged(saved.getTenant().getId());

            return toOverview(saved);
        }

        requireNoScheduledNextPeriod(tenantId);

        LocalDateTime effectiveAt = subscription.getCurrentPeriodEnd() != null
                && subscription.getCurrentPeriodEnd().isAfter(now)
                        ? subscription.getCurrentPeriodEnd()
                        : now;

        changeRepository.save(SubscriptionChange.builder()
                .tenantSubscription(subscription)
                .targetPlanVersion(target)
                .targetBillingCycle(cycle)
                .changeType(changeType)
                .status(SubscriptionChangeStatus.SCHEDULED)
                .effectiveAt(effectiveAt)
                .requestedByUserId(requestedByUserId)
                .build());

        subscription.setScheduledPlanVersion(target);
        TenantSubscription saved = subscriptionRepository.save(subscription);
        publishEntitlementChanged(saved.getTenant().getId());
        return toOverview(saved);
    }

    public void assertPreviewEligible(SubscriptionChangePreviewResponse preview) {
        if (preview == null || preview.eligible()) {
            return;
        }
        String details = preview.violations() == null ? ""
                : preview.violations().stream()
                        .map(v -> v.label() + ": " + v.currentUsage() + "/" + v.targetLimit() + " " + v.unit()
                                + " (reduce by " + v.excess() + " " + v.unit() + ")")
                        .collect(java.util.stream.Collectors.joining("; "));
        throw new ResponseStatusException(HttpStatus.CONFLICT,
                "PLAN_QUOTA_EXCEEDED: Current workspace usage exceeds " + preview.targetPlanCode()
                        + " plan limits" + (details.isBlank() ? "" : " — " + details));
    }

    private SubscriptionChangePreviewResponse buildQuotaCheckedPreview(
            String tenantId,
            PlanVersion current,
            PlanVersion target,
            String action,
            BillingCycle cycle,
            boolean checkoutRequired,
            boolean effectiveImmediately,
            List<String> baseWarnings,
            boolean checkQuotas) {
        if (!checkQuotas) {
            return new SubscriptionChangePreviewResponse(
                    current.getPlan().getCode(), target.getPlan().getCode(),
                    action, cycle, checkoutRequired, effectiveImmediately, baseWarnings, true, List.of());
        }
        List<QuotaViolation> violations = quotaValidator.validateForTargetPlan(tenantId, target);
        if (violations == null || violations.isEmpty()) {
            return new SubscriptionChangePreviewResponse(
                    current.getPlan().getCode(), target.getPlan().getCode(),
                    action, cycle, checkoutRequired, effectiveImmediately, baseWarnings, true, List.of());
        }
        List<String> combinedWarnings = new java.util.ArrayList<>(baseWarnings);
        for (QuotaViolation v : violations) {
            combinedWarnings.add(v.label() + ": using " + v.currentUsage() + " " + v.unit()
                    + " (limit " + v.targetLimit() + " " + v.unit()
                    + " — reduce by " + v.excess() + " " + v.unit() + ")");
        }
        return new SubscriptionChangePreviewResponse(
                current.getPlan().getCode(), target.getPlan().getCode(),
                action, cycle, checkoutRequired, effectiveImmediately, combinedWarnings, false, violations);
    }

    void publishEntitlementChanged(String tenantId) {
        Runnable publish = () -> doPublishEntitlementChanged(tenantId);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    publish.run();
                }
            });
        } else {
            publish.run();
        }
    }

    private void doPublishEntitlementChanged(String tenantId) {
        try {
            rabbitTemplate.convertAndSend(
                    SubscriptionEventsConfig.EXCHANGE,
                    SubscriptionEventsConfig.ENTITLEMENTS_CHANGED,
                    new SubscriptionEntitlementChangedEvent(tenantId, Instant.now()));
        } catch (RuntimeException exception) {
            // Subscription state remains authoritative in workspace-service; cache TTL is
            // the fallback.
            // Do not turn a successful billing mutation into a failed checkout when the
            // broker is unavailable.
            log.warn("Could not publish entitlement invalidation tenantId={}", tenantId, exception);
        }
    }

    private Optional<SubscriptionChange> findScheduledChange(String tenantId) {
        return changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED);
    }

    private void requireNoScheduledNextPeriod(String tenantId) {
        if (findScheduledChange(tenantId).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "PAID_NEXT_PERIOD_ALREADY_SCHEDULED: The next billing period is already paid and cannot be canceled or changed");
        }
    }

    private SubscriptionChangeType mapActionToChangeType(String action) {
        return switch (action) {
            case "CONVERT_TRIAL_TO_PAID" -> SubscriptionChangeType.TRIAL_CONVERSION;
            case "REACTIVATE_SUBSCRIPTION" -> SubscriptionChangeType.REACTIVATION;
            case "UPGRADE" -> SubscriptionChangeType.UPGRADE;
            case "DOWNGRADE" -> SubscriptionChangeType.DOWNGRADE;
            case "CHANGE_BILLING_CYCLE" -> SubscriptionChangeType.CHANGE_BILLING_CYCLE;
            case "RENEW_EARLY" -> SubscriptionChangeType.RENEW_EARLY;
            case "RETRY_PAYMENT" -> SubscriptionChangeType.PAYMENT_RECOVERY;
            case "RESUME_SUBSCRIPTION" -> SubscriptionChangeType.SUBSCRIPTION_RESUMED;
            default ->
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported change action: " + action);
        };
    }

    @Transactional(readOnly = true)
    public Optional<SubscriptionChangeResponse> getScheduledChange(String tenantId) {
        return changeRepository.findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                tenantId, SubscriptionChangeStatus.SCHEDULED)
                .map(this::toChangeResponse);
    }

    @Transactional
    public boolean applyScheduledChange(String changeId, LocalDateTime now) {
        SubscriptionChange change = changeRepository.findByIdForUpdate(changeId).orElse(null);
        if (change == null
                || change.getStatus() != SubscriptionChangeStatus.SCHEDULED
                || change.getEffectiveAt().isAfter(now)) {
            return false;
        }

        TenantSubscription subscription = change.getTenantSubscription();
        if (subscription == null) {
            return false;
        }
        String tenantId = subscription.getTenant() != null ? subscription.getTenant().getId() : null;
        if (tenantId != null) {
            subscription = subscriptionRepository.findByTenantIdForUpdate(tenantId).orElse(subscription);
        }
        if (subscription.getStatus() == SubscriptionStatus.SUSPENDED) {
            return false;
        }

        LocalDateTime periodStart = change.getEffectiveAt();
        BillingCycle cycle = change.getTargetBillingCycle();
        LocalDateTime periodEnd = cycle == BillingCycle.ANNUAL
                ? periodStart.plusYears(1)
                : periodStart.plusMonths(1);

        subscription.setCurrentPlanVersion(change.getTargetPlanVersion());
        subscription.setScheduledPlanVersion(null);
        subscription.setStatus(SubscriptionStatus.ACTIVE);
        subscription.setBillingCycle(cycle);
        subscription.setCancelAtPeriodEnd(false);
        subscription.setCurrentPeriodStart(periodStart);
        subscription.setCurrentPeriodEnd(periodEnd);
        TenantSubscription saved = subscriptionRepository.save(subscription);

        change.setStatus(SubscriptionChangeStatus.APPLIED);
        change.setFailureReason(null);
        changeRepository.save(change);

        publishEntitlementChanged(saved.getTenant().getId());
        return true;
    }

    @Transactional
    public TenantSubscription ensureSubscription(String tenantId) {
        return normalizeLifecycle(requireOrStartTrial(tenantId));
    }

    private TenantSubscription requireOrStartTrial(String tenantId) {
        return subscriptionRepository.findByTenantId(tenantId).orElseGet(() -> {
            Tenant tenant = tenantRepository.findByIdForUpdate(tenantId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
            return startDefaultTrial(tenant);
        });
    }

    private PlanVersion publishedVersion(String planCode) {
        return versionRepository.findFirstByPlanCodeIgnoreCaseAndStatusOrderByVersionNumberDesc(
                planCode.trim(), PlanVersionStatus.PUBLISHED)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "PLAN_NOT_FOUND: No published plan named " + planCode));
    }

    private SubscriptionOverviewResponse toOverview(TenantSubscription subscription) {
        PlanVersion current = subscription.getCurrentPlanVersion();
        String scheduledCode = subscription.getScheduledPlanVersion() == null ? null
                : subscription.getScheduledPlanVersion().getPlan().getCode();
        return new SubscriptionOverviewResponse(subscription.getId(), subscription.getTenant().getId(),
                current.getPlan().getCode(), current.getPlan().getName(), current.getVersionNumber(),
                subscription.getStatus(), subscription.getBillingCycle(), subscription.getTrialStartedAt(),
                subscription.getTrialEndsAt(), subscription.getTrialConsumedAt(),
                subscription.getCurrentPeriodStart(), subscription.getCurrentPeriodEnd(),
                subscription.isCancelAtPeriodEnd(), scheduledCode);
    }

    private SubscriptionChangeResponse toChangeResponse(SubscriptionChange change) {
        PlanVersion target = change.getTargetPlanVersion();
        return new SubscriptionChangeResponse(change.getId(), target.getPlan().getCode(),
                target.getVersionNumber(), change.getTargetBillingCycle(), change.getChangeType(),
                change.getStatus(), change.getEffectiveAt(), change.getRequestedByUserId(), change.getRequestedAt());
    }

    @Transactional
    public boolean expireIfOverdue(String tenantId, LocalDateTime now) {
        TenantSubscription subscription = subscriptionRepository.findByTenantIdForUpdate(tenantId).orElse(null);
        if (subscription == null) {
            return false;
        }
        if (subscription.getStatus() == SubscriptionStatus.TRIAL
                && subscription.getTrialEndsAt() != null
                && !subscription.getTrialEndsAt().isAfter(now)) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            if (subscription.getTrialConsumedAt() == null) {
                subscription.setTrialConsumedAt(subscription.getTrialEndsAt());
            }
            subscriptionRepository.save(subscription);
            publishEntitlementChanged(tenantId);
            return true;
        }
        if (subscription.getStatus() == SubscriptionStatus.PAST_DUE
                && (subscription.getCurrentPeriodEnd() == null
                        || !subscription.getCurrentPeriodEnd()
                                .plusDays(EntitlementService.PAST_DUE_GRACE_DAYS)
                                .isAfter(now))) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setScheduledPlanVersion(null);
            subscriptionRepository.save(subscription);
            publishEntitlementChanged(tenantId);
            return true;
        }
        if ((subscription.getStatus() == SubscriptionStatus.ACTIVE
                || subscription.getStatus() == SubscriptionStatus.CANCELED)
                && subscription.getCurrentPeriodEnd() != null
                && !subscription.getCurrentPeriodEnd().isAfter(now)
                && !hasDueScheduledChange(tenantId, now)) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setScheduledPlanVersion(null);
            subscriptionRepository.save(subscription);
            publishEntitlementChanged(tenantId);
            return true;
        }
        return false;
    }

    private boolean hasDueScheduledChange(String tenantId, LocalDateTime now) {
        return findScheduledChange(tenantId)
                .map(change -> EntitlementService.isScheduledChangeDue(change, now))
                .orElse(false);
    }

    private TenantSubscription normalizeLifecycle(TenantSubscription subscription) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        boolean overdueTrial = subscription.getStatus() == SubscriptionStatus.TRIAL
                && subscription.getTrialEndsAt() != null
                && !subscription.getTrialEndsAt().isAfter(now);
        boolean overduePastDue = subscription.getStatus() == SubscriptionStatus.PAST_DUE
                && (subscription.getCurrentPeriodEnd() == null
                        || !subscription.getCurrentPeriodEnd()
                                .plusDays(EntitlementService.PAST_DUE_GRACE_DAYS)
                                .isAfter(now));
        boolean overduePaid = (subscription.getStatus() == SubscriptionStatus.ACTIVE
                || subscription.getStatus() == SubscriptionStatus.CANCELED)
                && subscription.getCurrentPeriodEnd() != null
                && !subscription.getCurrentPeriodEnd().isAfter(now)
                && subscription.getTenant() != null
                && !hasDueScheduledChange(subscription.getTenant().getId(), now);

        if (!overdueTrial && !overduePastDue && !overduePaid) {
            return subscription;
        }

        // Re-acquire with pessimistic lock when transitioning to EXPIRED so concurrent
        // getOverview + getEntitlements requests do not collide on @Version.
        String tenantId = subscription.getTenant() != null ? subscription.getTenant().getId() : null;
        if (tenantId != null) {
            TenantSubscription locked = subscriptionRepository.findByTenantIdForUpdate(tenantId).orElse(null);
            if (locked != null) {
                subscription = locked;
                if (subscription.getStatus() == SubscriptionStatus.EXPIRED) {
                    return subscription;
                }
            }
        }

        if (subscription.getStatus() == SubscriptionStatus.TRIAL
                && subscription.getTrialEndsAt() != null
                && !subscription.getTrialEndsAt().isAfter(now)) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            if (subscription.getTrialConsumedAt() == null) {
                subscription.setTrialConsumedAt(subscription.getTrialEndsAt());
            }
            TenantSubscription saved = subscriptionRepository.save(subscription);
            TenantSubscription result = saved != null ? saved : subscription;
            if (result.getTenant() != null && result.getTenant().getId() != null) {
                publishEntitlementChanged(result.getTenant().getId());
            }
            return result;
        }
        if (subscription.getStatus() == SubscriptionStatus.PAST_DUE
                && (subscription.getCurrentPeriodEnd() == null
                        || !subscription.getCurrentPeriodEnd()
                                .plusDays(EntitlementService.PAST_DUE_GRACE_DAYS)
                                .isAfter(now))) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setScheduledPlanVersion(null);
            TenantSubscription saved = subscriptionRepository.save(subscription);
            TenantSubscription result = saved != null ? saved : subscription;
            if (result.getTenant() != null && result.getTenant().getId() != null) {
                publishEntitlementChanged(result.getTenant().getId());
            }
            return result;
        }
        if ((subscription.getStatus() == SubscriptionStatus.ACTIVE
                || subscription.getStatus() == SubscriptionStatus.CANCELED)
                && subscription.getCurrentPeriodEnd() != null
                && !subscription.getCurrentPeriodEnd().isAfter(now)
                && subscription.getTenant() != null
                && !hasDueScheduledChange(subscription.getTenant().getId(), now)) {
            subscription.setStatus(SubscriptionStatus.EXPIRED);
            subscription.setCancelAtPeriodEnd(false);
            subscription.setScheduledPlanVersion(null);
            TenantSubscription saved = subscriptionRepository.save(subscription);
            TenantSubscription result = saved != null ? saved : subscription;
            publishEntitlementChanged(result.getTenant().getId());
            return result;
        }
        return subscription;
    }
}
