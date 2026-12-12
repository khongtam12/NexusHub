package iuh.fit.knowledgeservice.service.plan;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import feign.FeignException;
import iuh.fit.knowledgeservice.client.WorkspaceEntitlementsClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlanEntitlementGuard {
    private final WorkspaceEntitlementsClient workspaceClient;
    private final Cache<String, WorkspaceEntitlements> cache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .build();

    public void requireFeature(String tenantId, String featureKey) {
        WorkspaceEntitlements entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, featureKey);
        if (entitlements.features() == null
                || !Boolean.TRUE.equals(entitlements.features().get(featureKey))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "PLAN_UPGRADE_REQUIRED: " + featureKey + " is not included in plan "
                            + entitlements.planCode());
        }
    }

    public boolean checkCleanupRouteAccess(String tenantId) {
        WorkspaceEntitlements entitlements = resolve(tenantId);
        String mode = entitlements.effectiveAccessMode();
        if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support.");
        }
        if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
            return true;
        }
        if (entitlements.features() == null
                || !Boolean.TRUE.equals(entitlements.features().get("KNOWLEDGE_BASE"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "PLAN_UPGRADE_REQUIRED: KNOWLEDGE_BASE is not included in plan "
                            + entitlements.planCode());
        }
        return false;
    }

    public void requireQuotaCapacity(String tenantId, String quotaKey, long currentUsage, long requestedUsage) {
        WorkspaceEntitlements entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, quotaKey);
        WorkspaceEntitlements.QuotaValue quota = entitlements.quotas() == null
                ? null
                : entitlements.quotas().get(quotaKey);
        if (quota == null) {
            throw unavailable("quota " + quotaKey + " is missing from the plan response");
        }
        if (quota.unlimited() || quota.limit() == null) {
            return;
        }

        long limitBytes;
        long projectedUsage;
        try {
            limitBytes = Math.multiplyExact(quota.limit(), 1024L * 1024L);
            projectedUsage = Math.addExact(currentUsage, requestedUsage);
        } catch (ArithmeticException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "KNOWLEDGE_QUOTA_VALUE_INVALID: quota calculation overflow");
        }
        if (projectedUsage > limitBytes) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "PLAN_QUOTA_EXCEEDED: " + quotaKey
                            + " currentBytes=" + currentUsage
                            + " requestedBytes=" + requestedUsage
                            + " limitBytes=" + limitBytes);
        }
    }

    private WorkspaceEntitlements resolve(String tenantId) {
        WorkspaceEntitlements cached = cache.getIfPresent(tenantId);
        if (cached != null)
            return cached;
        try {
            WorkspaceEntitlementsEnvelope response = workspaceClient.getEntitlements(tenantId);
            if (response == null || response.data() == null)
                throw unavailable("empty response");
            cache.put(tenantId, response.data());
            return response.data();
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (FeignException exception) {
            Throwable cause = exception.getCause();
            log.warn("Could not resolve knowledge entitlements tenantId={} status={} failure={} cause={}",
                    tenantId, exception.status(), exception.getClass().getSimpleName(),
                    cause == null ? "none" : cause.getClass().getName());
            throw unavailable(exception.status() >= 200 && exception.status() < 300
                    ? "could not read successful workspace-service response"
                    : "workspace-service request failed");
        } catch (RuntimeException exception) {
            log.warn("Could not resolve knowledge entitlements tenantId={}: {}", tenantId, exception.getMessage());
            throw unavailable("workspace-service is unavailable");
        }
    }

    public void invalidate(String tenantId) {
        cache.invalidate(tenantId);
    }

    private void requireActiveAccess(WorkspaceEntitlements entitlements, String entitlementKey) {
        String mode = entitlements.effectiveAccessMode();
        if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support."
                            + " [entitlement=" + entitlementKey + "]");
        }
        if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_EXPIRED: Your subscription has expired. Renew or clean up resources to reactivate."
                            + " [entitlement=" + entitlementKey + "]");
        }
    }

    private ResponseStatusException unavailable(String reason) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "PLAN_ENTITLEMENTS_UNAVAILABLE: " + reason);
    }
}
