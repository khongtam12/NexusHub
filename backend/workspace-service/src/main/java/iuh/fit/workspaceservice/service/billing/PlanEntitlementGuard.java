package iuh.fit.workspaceservice.service.billing;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * Enforces the resolved, versioned subscription contract inside workspace-service.
 * Callers pass current usage so this guard stays independent of feature repositories.
 */
@Service
@RequiredArgsConstructor
public class PlanEntitlementGuard {
    private final SubscriptionService subscriptionService;
    private final EntitlementService entitlementService;

    public ResolvedEntitlements resolve(String tenantId) {
        subscriptionService.ensureSubscription(tenantId);
        return entitlementService.resolve(tenantId);
    }

    public void requireFeature(String tenantId, String featureKey) {
        ResolvedEntitlements entitlements = resolve(tenantId);
        if (!Boolean.TRUE.equals(entitlements.features().get(featureKey))) {
            throw upgradeRequired(entitlements.planCode(), featureKey,
                    "This feature is not included in the current plan");
        }
    }

    public void requireQuotaCapacity(String tenantId, String quotaKey, long currentUsage) {
        ResolvedEntitlements entitlements = resolve(tenantId);
        ResolvedEntitlements.QuotaValue quota = entitlements.quotas().get(quotaKey);
        if (quota == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PLAN_ENTITLEMENT_UNAVAILABLE: The plan does not define quota " + quotaKey);
        }
        if (!quota.unlimited() && quota.limit() != null && currentUsage >= quota.limit()) {
            throw upgradeRequired(entitlements.planCode(), quotaKey,
                    "Current usage " + currentUsage + " has reached the plan limit " + quota.limit());
        }
    }

    private ResponseStatusException upgradeRequired(String planCode, String entitlementKey, String reason) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN,
                "PLAN_UPGRADE_REQUIRED: " + reason + " [plan=" + planCode
                        + ", entitlement=" + entitlementKey + "]");
    }
}
