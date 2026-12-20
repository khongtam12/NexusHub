package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.billing.PlanFeatureGrantRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditAdjustmentRepository;
import iuh.fit.workspaceservice.repository.billing.TenantAiCreditTopupGrantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Objects;

@Service
public class EntitlementService {
    public static final long PAST_DUE_GRACE_DAYS = 7L;

    private final TenantSubscriptionRepository subscriptionRepository;
    private final PlanFeatureGrantRepository featureGrantRepository;
    private final PlanQuotaLimitRepository quotaLimitRepository;
    private final SubscriptionChangeRepository changeRepository;
    private final ObjectProvider<TenantAiCreditAdjustmentRepository> aiCreditAdjustmentRepositoryProvider;
    private final ObjectProvider<TenantAiCreditTopupGrantRepository> aiCreditTopupGrantRepositoryProvider;

    @Autowired
    public EntitlementService(
            TenantSubscriptionRepository subscriptionRepository,
            PlanFeatureGrantRepository featureGrantRepository,
            PlanQuotaLimitRepository quotaLimitRepository,
            SubscriptionChangeRepository changeRepository,
            ObjectProvider<TenantAiCreditAdjustmentRepository> aiCreditAdjustmentRepositoryProvider,
            ObjectProvider<TenantAiCreditTopupGrantRepository> aiCreditTopupGrantRepositoryProvider) {
        this.subscriptionRepository = subscriptionRepository;
        this.featureGrantRepository = featureGrantRepository;
        this.quotaLimitRepository = quotaLimitRepository;
        this.changeRepository = changeRepository;
        this.aiCreditAdjustmentRepositoryProvider = aiCreditAdjustmentRepositoryProvider;
        this.aiCreditTopupGrantRepositoryProvider = aiCreditTopupGrantRepositoryProvider;
    }

    public EntitlementService(
            TenantSubscriptionRepository subscriptionRepository,
            PlanFeatureGrantRepository featureGrantRepository,
            PlanQuotaLimitRepository quotaLimitRepository,
            SubscriptionChangeRepository changeRepository,
            ObjectProvider<TenantAiCreditAdjustmentRepository> aiCreditAdjustmentRepositoryProvider) {
        this(subscriptionRepository, featureGrantRepository, quotaLimitRepository, changeRepository,
                aiCreditAdjustmentRepositoryProvider, null);
    }

    public EntitlementService(
            TenantSubscriptionRepository subscriptionRepository,
            PlanFeatureGrantRepository featureGrantRepository,
            PlanQuotaLimitRepository quotaLimitRepository,
            SubscriptionChangeRepository changeRepository) {
        this(subscriptionRepository, featureGrantRepository, quotaLimitRepository, changeRepository, null, null);
    }

    @Transactional(readOnly = true)
    public ResolvedEntitlements resolve(String tenantId) {
        TenantSubscription subscription = subscriptionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "SUBSCRIPTION_NOT_FOUND: Workspace has no subscription"));
        var version = subscription.getCurrentPlanVersion();
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);

        var scheduledChange = changeRepository
                .findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                        tenantId, SubscriptionChangeStatus.SCHEDULED);
        boolean hasDueScheduledChange = scheduledChange
                .map(change -> isScheduledChangeDue(change, now))
                .orElse(false);

        SubscriptionAccessMode accessMode = resolveAccessMode(subscription, hasDueScheduledChange, now);

        var features = new LinkedHashMap<String, Boolean>();
        featureGrantRepository.findByPlanVersionId(version.getId())
                .forEach(grant -> features.put(
                        grant.getFeature().getFeatureKey(),
                        accessMode == SubscriptionAccessMode.FULL && grant.isEnabled()));

        var quotas = new LinkedHashMap<String, ResolvedEntitlements.QuotaValue>();
        quotaLimitRepository.findByPlanVersionId(version.getId())
                .forEach(limit -> quotas.put(limit.getQuota().getQuotaKey(),
                        new ResolvedEntitlements.QuotaValue(limit.getLimitValue(), limit.isUnlimited())));

        if (accessMode == SubscriptionAccessMode.FULL
                && scheduledChange.isPresent()
                && scheduledChange.get().getTargetPlanVersion() != null) {
            var targetVersion = scheduledChange.get().getTargetPlanVersion();
            if (!Objects.equals(targetVersion.getId(), version.getId())) {
                quotaLimitRepository.findByPlanVersionId(targetVersion.getId())
                        .forEach(targetLimit -> {
                            String key = targetLimit.getQuota().getQuotaKey();
                            var scheduledQuota = new ResolvedEntitlements.QuotaValue(
                                    targetLimit.getLimitValue(), targetLimit.isUnlimited());
                            quotas.merge(key, scheduledQuota, EntitlementService::minQuota);
                        });
            }
        }

        long activeAiCreditDelta = 0L;
        if (aiCreditAdjustmentRepositoryProvider != null) {
            TenantAiCreditAdjustmentRepository adjustmentRepository = aiCreditAdjustmentRepositoryProvider
                    .getIfAvailable();
            if (adjustmentRepository != null) {
                activeAiCreditDelta = adjustmentRepository.sumActiveDeltaForPeriodOrAll(
                        tenantId, subscription.getCurrentPeriodStart(), now);
            }
        }

        long activeTopupGrantedMicro = 0L;
        if (aiCreditTopupGrantRepositoryProvider != null) {
            TenantAiCreditTopupGrantRepository grantRepository = aiCreditTopupGrantRepositoryProvider.getIfAvailable();
            if (grantRepository != null) {
                activeTopupGrantedMicro = grantRepository.sumActiveGrantedMicroForPeriodOrAll(
                        tenantId, subscription.getCurrentPeriodStart(), now);
            }
        }

        return new ResolvedEntitlements(
                version.getPlan().getCode(),
                version.getVersionNumber(),
                subscription.getStatus(),
                accessMode,
                features,
                quotas,
                subscription.getCurrentPeriodStart(),
                subscription.getCurrentPeriodEnd(),
                activeAiCreditDelta,
                activeTopupGrantedMicro);
    }

    @Transactional(readOnly = true)
    public boolean hasFeature(String tenantId, String featureKey) {
        ResolvedEntitlements resolved = resolve(tenantId);
        return resolved.accessMode() == SubscriptionAccessMode.FULL
                && Boolean.TRUE.equals(resolved.features().get(featureKey));
    }

    static ResolvedEntitlements.QuotaValue minQuota(
            ResolvedEntitlements.QuotaValue current,
            ResolvedEntitlements.QuotaValue scheduled) {
        if (current == null) {
            return scheduled;
        }
        if (scheduled == null) {
            return current;
        }
        if (current.unlimited() && scheduled.unlimited()) {
            return current;
        }
        if (current.unlimited()) {
            return scheduled;
        }
        if (scheduled.unlimited()) {
            return current;
        }
        if (current.limit() == null) {
            return scheduled;
        }
        if (scheduled.limit() == null) {
            return current;
        }
        return current.limit() <= scheduled.limit() ? current : scheduled;
    }

    static boolean isScheduledChangeDue(SubscriptionChange change, LocalDateTime now) {
        return change != null
                && change.getStatus() == SubscriptionChangeStatus.SCHEDULED
                && change.getEffectiveAt() != null
                && !change.getEffectiveAt().isAfter(now);
    }

    static SubscriptionAccessMode resolveAccessMode(
            TenantSubscription subscription,
            boolean hasDueScheduledChange,
            LocalDateTime now) {
        SubscriptionStatus status = subscription.getStatus();
        if (status == SubscriptionStatus.SUSPENDED) {
            return SubscriptionAccessMode.SUSPENDED_LOCKED;
        }
        if (status == SubscriptionStatus.EXPIRED) {
            return SubscriptionAccessMode.EXPIRED_RECOVERY;
        }
        if (status == SubscriptionStatus.CANCELED) {
            // Canceled-at-period-end keeps access until the paid period actually ends.
            if (subscription.getCurrentPeriodEnd() != null && subscription.getCurrentPeriodEnd().isAfter(now)) {
                return SubscriptionAccessMode.FULL;
            }
            return SubscriptionAccessMode.EXPIRED_RECOVERY;
        }
        if (status == SubscriptionStatus.TRIAL) {
            if (subscription.getTrialEndsAt() != null && !subscription.getTrialEndsAt().isAfter(now)) {
                return SubscriptionAccessMode.EXPIRED_RECOVERY;
            }
            return SubscriptionAccessMode.FULL;
        }
        if (status == SubscriptionStatus.PAST_DUE) {
            // Bounded grace period for payment recovery; after grace ends, enter
            // EXPIRED_RECOVERY.
            if (subscription.getCurrentPeriodEnd() != null
                    && subscription.getCurrentPeriodEnd().plusDays(PAST_DUE_GRACE_DAYS).isAfter(now)) {
                return SubscriptionAccessMode.FULL;
            }
            return SubscriptionAccessMode.EXPIRED_RECOVERY;
        }
        if (status == SubscriptionStatus.ACTIVE) {
            if (!hasDueScheduledChange
                    && subscription.getCurrentPeriodEnd() != null
                    && !subscription.getCurrentPeriodEnd().isAfter(now)) {
                return SubscriptionAccessMode.EXPIRED_RECOVERY;
            }
            return SubscriptionAccessMode.FULL;
        }
        return SubscriptionAccessMode.EXPIRED_RECOVERY;
    }
}
