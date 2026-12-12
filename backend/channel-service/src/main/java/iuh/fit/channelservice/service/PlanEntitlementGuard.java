package iuh.fit.channelservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import feign.FeignException;
import iuh.fit.channelservice.client.WorkspaceClient;
import iuh.fit.channelservice.dto.response.ApiResponse;
import iuh.fit.channelservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.channelservice.exception.PlanEntitlementException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Service
@RequiredArgsConstructor
@Slf4j
public class PlanEntitlementGuard {
    private final WorkspaceClient workspaceClient;
    private final Cache<String, WorkspaceEntitlementsResponse> entitlementCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .recordStats()
            .build();

    public void requireQuotaCapacity(String tenantId, String quotaKey, long currentUsage) {
        WorkspaceEntitlementsResponse entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, quotaKey);
        WorkspaceEntitlementsResponse.QuotaValue quota = entitlements.quotas() == null
                ? null : entitlements.quotas().get(quotaKey);
        if (quota == null) {
            throw unavailable("Missing quota " + quotaKey + " for tenant " + tenantId);
        }
        if (!quota.unlimited() && quota.limit() != null && currentUsage >= quota.limit()) {
            throw new PlanEntitlementException(HttpStatus.FORBIDDEN,
                    "PLAN_UPGRADE_REQUIRED: " + quotaKey + " limit " + quota.limit()
                            + " reached for plan " + entitlements.planCode());
        }
    }

    private void requireActiveAccess(WorkspaceEntitlementsResponse entitlements, String entitlementKey) {
        String mode = entitlements.effectiveAccessMode();
        if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
            throw new PlanEntitlementException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support."
                            + " [entitlement=" + entitlementKey + "]");
        }
        if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
            throw new PlanEntitlementException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_EXPIRED: Your subscription has expired. Renew or clean up resources to reactivate."
                            + " [entitlement=" + entitlementKey + "]");
        }
    }

    private WorkspaceEntitlementsResponse resolve(String tenantId) {
        WorkspaceEntitlementsResponse cached = entitlementCache.getIfPresent(tenantId);
        if (cached != null) {
            return cached;
        }
        try {
            ApiResponse<WorkspaceEntitlementsResponse> response = workspaceClient.getEntitlements(tenantId);
            if (response == null || response.getData() == null) {
                throw unavailable("Workspace returned no entitlements for tenant " + tenantId);
            }
            WorkspaceEntitlementsResponse resolved = response.getData();
            entitlementCache.put(tenantId, resolved);
            return resolved;
        } catch (PlanEntitlementException exception) {
            throw exception;
        } catch (FeignException exception) {
            log.warn("Could not resolve channel entitlements tenantId={} status={}", tenantId,
                    exception.status(), exception);
            throw unavailable("Plan entitlements are temporarily unavailable");
        } catch (RuntimeException exception) {
            log.warn("Could not resolve channel entitlements tenantId={}", tenantId, exception);
            throw unavailable("Plan entitlements are temporarily unavailable");
        }
    }

    public void invalidate(String tenantId) {
        entitlementCache.invalidate(tenantId);
    }

    private static PlanEntitlementException unavailable(String message) {
        return new PlanEntitlementException(HttpStatus.SERVICE_UNAVAILABLE,
                "PLAN_ENTITLEMENTS_UNAVAILABLE: " + message);
    }
}
