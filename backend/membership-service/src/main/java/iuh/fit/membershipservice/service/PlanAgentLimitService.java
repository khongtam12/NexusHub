package iuh.fit.membershipservice.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import iuh.fit.membershipservice.client.WorkspaceClient;
import iuh.fit.membershipservice.dto.response.ApiResponse;
import iuh.fit.membershipservice.dto.response.WorkspaceEntitlementsResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.repository.MemberRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Duration;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlanAgentLimitService {
    public static final String MAX_AGENTS = "MAX_AGENTS";

    private final WorkspaceClient workspaceClient;
    private final MemberRepository memberRepository;
    private final Cache<String, WorkspaceEntitlementsResponse> entitlementCache = Caffeine.newBuilder()
            .maximumSize(10_000)
            .expireAfterWrite(Duration.ofSeconds(60))
            .recordStats()
            .build();

    public void assertCanAddAgent(String tenantId) {
        WorkspaceEntitlementsResponse entitlements = resolve(tenantId);
        if (entitlements != null) {
            String mode = entitlements.effectiveAccessMode();
            if ("SUSPENDED_LOCKED".equalsIgnoreCase(mode)) {
                throw new AppException(ErrorCode.SUBSCRIPTION_SUSPENDED);
            }
            if ("EXPIRED_RECOVERY".equalsIgnoreCase(mode)) {
                throw new AppException(ErrorCode.SUBSCRIPTION_EXPIRED);
            }
        }

        WorkspaceEntitlementsResponse.QuotaValue quota = entitlements == null || entitlements.quotas() == null
                ? null
                : entitlements.quotas().get(MAX_AGENTS);
        if (quota == null) {
            log.error("Subscription for tenantId={} does not define {}", tenantId, MAX_AGENTS);
            throw new AppException(ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE);
        }
        if (quota.unlimited()) {
            return;
        }
        if (quota.limit() == null) {
            log.error("Subscription quota {} has neither a limit nor unlimited=true for tenantId={}",
                    MAX_AGENTS, tenantId);
            throw new AppException(ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE);
        }

        long activeAgents = memberRepository.countByTenantIdAndStatus(tenantId, MembershipStatus.ACTIVE);
        if (activeAgents >= quota.limit()) {
            throw new AppException(ErrorCode.AGENT_LIMIT_REACHED);
        }
    }

    private WorkspaceEntitlementsResponse resolve(String tenantId) {
        WorkspaceEntitlementsResponse cached = entitlementCache.getIfPresent(tenantId);
        if (cached != null) {
            return cached;
        }
        try {
            ApiResponse<WorkspaceEntitlementsResponse> response = workspaceClient.getEntitlements(tenantId);
            WorkspaceEntitlementsResponse resolved = response == null ? null : response.getData();
            if (resolved != null) {
                entitlementCache.put(tenantId, resolved);
            }
            return resolved;
        } catch (RuntimeException exception) {
            log.error("Could not resolve subscription entitlements for tenantId={}", tenantId, exception);
            throw new AppException(ErrorCode.PLAN_ENTITLEMENTS_UNAVAILABLE);
        }
    }

    public void invalidate(String tenantId) {
        entitlementCache.invalidate(tenantId);
    }
}
