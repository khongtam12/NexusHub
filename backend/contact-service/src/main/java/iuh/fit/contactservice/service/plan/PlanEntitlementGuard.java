package iuh.fit.contactservice.service.plan;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import feign.FeignException;
import iuh.fit.contactservice.client.WorkspaceEntitlementsClient;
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

    public void requireContactManagement(String tenantId) {
        WorkspaceEntitlements entitlements = resolve(tenantId);
        String mode = entitlements.effectiveAccessMode();
        if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_SUSPENDED: Workspace subscription is suspended. Contact support.");
        }
        if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "SUBSCRIPTION_EXPIRED: Your subscription has expired. Renew to restore access.");
        }
        if (entitlements.features() == null
                || !Boolean.TRUE.equals(entitlements.features().get("CONTACT_MANAGEMENT"))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "PLAN_UPGRADE_REQUIRED: CONTACT_MANAGEMENT is not included in plan "
                            + entitlements.planCode());
        }
    }

    private WorkspaceEntitlements resolve(String tenantId) {
        WorkspaceEntitlements cached = cache.getIfPresent(tenantId);
        if (cached != null) return cached;
        try {
            WorkspaceEntitlementsEnvelope response = workspaceClient.getEntitlements(tenantId);
            if (response == null || response.data() == null) throw unavailable("empty response");
            cache.put(tenantId, response.data());
            return response.data();
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (FeignException exception) {
            log.warn("Could not resolve contact entitlements tenantId={} status={}", tenantId, exception.status());
            throw unavailable("workspace-service returned " + exception.status());
        } catch (RuntimeException exception) {
            log.warn("Could not resolve contact entitlements tenantId={}: {}", tenantId, exception.getMessage());
            throw unavailable("workspace-service is unavailable");
        }
    }

    public void invalidate(String tenantId) {
        cache.invalidate(tenantId);
    }

    private ResponseStatusException unavailable(String reason) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "PLAN_ENTITLEMENTS_UNAVAILABLE: " + reason);
    }
}
