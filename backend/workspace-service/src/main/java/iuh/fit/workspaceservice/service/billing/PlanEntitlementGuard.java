package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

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
        requireActiveAccess(entitlements, featureKey);
        if (!Boolean.TRUE.equals(entitlements.features().get(featureKey))) {
            throw upgradeRequired(entitlements.planCode(), featureKey,
                    "This feature is not included in the current plan");
        }
    }

    public void requireQuotaCapacity(String tenantId, String quotaKey, long currentUsage) {
        ResolvedEntitlements entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, quotaKey);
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

    public void requireActiveSubscription(String tenantId, String actionKey) {
        ResolvedEntitlements entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, actionKey);
    }

    public void requireCleanupOrActiveAccess(String tenantId) {
        ResolvedEntitlements entitlements = resolve(tenantId);
        if (entitlements.accessMode() == SubscriptionAccessMode.SUSPENDED_LOCKED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support.");
        }
    }

    private void requireActiveAccess(ResolvedEntitlements entitlements, String entitlementKey) {
        if (entitlements.accessMode() == SubscriptionAccessMode.SUSPENDED_LOCKED) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support."
                            + " [entitlement=" + entitlementKey + "]");
        }
        if (entitlements.accessMode() == SubscriptionAccessMode.EXPIRED_RECOVERY) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_EXPIRED: Your subscription has expired. Renew or clean up resources to reactivate."
                            + " [entitlement=" + entitlementKey + "]");
        }
    }

    private ResponseStatusException upgradeRequired(String planCode, String entitlementKey, String reason) {
        return new ResponseStatusException(HttpStatus.FORBIDDEN,
                "PLAN_UPGRADE_REQUIRED: " + reason + " [plan=" + planCode
                        + ", entitlement=" + entitlementKey + "]");
    }
}
