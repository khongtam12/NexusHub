package iuh.fit.conversationservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import feign.FeignException;
import iuh.fit.conversationservice.client.WorkspaceEntitlementsClient;
import iuh.fit.conversationservice.dto.response.ApiResponse;
import iuh.fit.conversationservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.model.AssignmentMethod;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlanEntitlementGuard {
    private final WorkspaceEntitlementsClient workspaceClient;
    private final Cache<String, WorkspaceEntitlementsResponse> entitlementCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofMinutes(5))
            .recordStats()
            .build();

    public WorkspaceEntitlementsResponse resolve(String tenantId) {
        WorkspaceEntitlementsResponse cached = entitlementCache.getIfPresent(tenantId);
        if (cached != null) {
            return cached;
        }
        try {
            ApiResponse<WorkspaceEntitlementsResponse> response = workspaceClient.getEntitlements(tenantId);
            if (response == null || response.getData() == null) {
                throw unavailable(tenantId, "empty response");
            }
            WorkspaceEntitlementsResponse resolved = response.getData();
            entitlementCache.put(tenantId, resolved);
            return resolved;
        } catch (AppException exception) {
            throw exception;
        } catch (FeignException exception) {
            log.warn("Could not resolve plan entitlements tenantId={} status={}: {}",
                    tenantId, exception.status(), exception.getMessage());
            throw unavailable(tenantId, "workspace-service returned " + exception.status());
        } catch (RuntimeException exception) {
            log.warn("Could not resolve plan entitlements tenantId={}: {}", tenantId, exception.getMessage());
            throw unavailable(tenantId, "workspace-service is unavailable");
        }
    }

    public enum FeatureCheckResult {
        ALLOWED,
        DENIED,
        UNAVAILABLE
    }

    public void invalidate(String tenantId) {
        entitlementCache.invalidate(tenantId);
    }

    public FeatureCheckResult checkFeature(String tenantId, String featureKey) {
        if (tenantId == null || tenantId.isBlank() || featureKey == null || featureKey.isBlank()) {
            return FeatureCheckResult.DENIED;
        }
        try {
            WorkspaceEntitlementsResponse entitlements = resolve(tenantId);
            if (!"FULL".equalsIgnoreCase(entitlements.effectiveAccessMode())) {
                return FeatureCheckResult.DENIED;
            }
            return (entitlements.features() != null
                    && Boolean.TRUE.equals(entitlements.features().get(featureKey)))
                    ? FeatureCheckResult.ALLOWED
                    : FeatureCheckResult.DENIED;
        } catch (RuntimeException exception) {
            log.warn("Runtime feature check unavailable tenantId={} featureKey={}: {}",
                    tenantId, featureKey, exception.getMessage());
            return FeatureCheckResult.UNAVAILABLE;
        }
    }

    public boolean hasFeature(String tenantId, String featureKey) {
        return checkFeature(tenantId, featureKey) == FeatureCheckResult.ALLOWED;
    }

    public boolean hasAssignmentMethodFeature(String tenantId, AssignmentMethod method) {
        if (method == null || method == AssignmentMethod.MANUAL) {
            return true;
        }
        return switch (method) {
            case ROUND_ROBIN -> hasFeature(tenantId, "ROUND_ROBIN_ASSIGNMENT");
            case BALANCED -> hasFeature(tenantId, "BALANCED_ASSIGNMENT");
            case SKILL_BASED -> hasFeature(tenantId, "SKILL_BASED_ROUTING");
            case MANUAL -> true;
        };
    }

    public void requireFeature(String tenantId, String featureKey) {
        WorkspaceEntitlementsResponse entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, featureKey);
        if (entitlements.features() == null
                || !Boolean.TRUE.equals(entitlements.features().get(featureKey))) {
            throw new AppException(ErrorCode.PLAN_UPGRADE_REQUIRED,
                    "PLAN_UPGRADE_REQUIRED: " + featureKey + " is not included in plan "
                            + entitlements.planCode());
        }
    }

    public void requireQuotaCapacity(String tenantId, String quotaKey, long currentUsage) {
        WorkspaceEntitlementsResponse entitlements = resolve(tenantId);
        requireActiveAccess(entitlements, quotaKey);
        WorkspaceEntitlementsResponse.QuotaValue quota = entitlements.quotas() == null
                ? null
                : entitlements.quotas().get(quotaKey);
        if (quota == null) {
            throw unavailable(tenantId, "missing quota " + quotaKey);
        }
        if (!quota.unlimited() && quota.limit() != null && currentUsage >= quota.limit()) {
            throw new AppException(ErrorCode.PLAN_UPGRADE_REQUIRED,
                    "PLAN_UPGRADE_REQUIRED: " + quotaKey + " limit " + quota.limit()
                            + " has been reached for plan " + entitlements.planCode());
        }
    }

    private void requireActiveAccess(WorkspaceEntitlementsResponse entitlements, String entitlementKey) {
        String mode = entitlements.effectiveAccessMode();
        if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
            throw new AppException(ErrorCode.PLAN_UPGRADE_REQUIRED,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support.");
        }
        if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
            throw new AppException(ErrorCode.PLAN_UPGRADE_REQUIRED,
                    "SUBSCRIPTION_EXPIRED: Your subscription has expired. Renew or clean up resources to reactivate.");
        }
    }

    private AppException unavailable(String tenantId, String reason) {
        return new AppException(ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE,
                "PLAN_ENTITLEMENTS_UNAVAILABLE: Cannot verify subscription for workspace "
                        + tenantId + " (" + reason + ")");
    }
}
