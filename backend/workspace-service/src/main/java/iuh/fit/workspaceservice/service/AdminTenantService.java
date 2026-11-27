package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.response.AdminTenantDetailResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantStatsResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.TenantAdminAction;
import iuh.fit.workspaceservice.service.billing.EntitlementService;
import iuh.fit.workspaceservice.service.billing.ResolvedEntitlements;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminTenantService {

    private static final Set<TenantStatus> LOCK_TOGGLEABLE_STATUSES =
            Set.of(TenantStatus.ACTIVE, TenantStatus.SUSPENDED);

    private final TenantRepository tenantRepository;
    private final MembershipClient membershipClient;
    private final AdminAuditRecorder auditRecorder;
    private final TenantService tenantService;
    private final TenantCacheEvictor cacheEvictor;
    private final ObjectProvider<TenantSubscriptionRepository> subscriptionRepositoryProvider;
    private final ObjectProvider<EntitlementService> entitlementServiceProvider;

    @Transactional(readOnly = true)
    public AdminTenantStatsResponse stats() {
        return stats(LocalDateTime.now(ZoneOffset.UTC));
    }

    AdminTenantStatsResponse stats(LocalDateTime now) {
        Map<String, Long> byStatus = new LinkedHashMap<>();
        for (TenantStatus status : TenantStatus.values()) {
            byStatus.put(status.name(), tenantRepository.countByStatus(status));
        }
        return new AdminTenantStatsResponse(
                tenantRepository.count(),
                byStatus,
                tenantRepository.countByCreatedAtAfter(now.minusDays(7)),
                tenantRepository.countByCreatedAtAfter(now.minusDays(30)));
    }

    @Transactional(readOnly = true)
    public Page<AdminTenantResponse> search(String query, TenantStatus status, Pageable pageable) {
        return tenantRepository.findAll(filter(query, status), pageable)
                .map(this::toResponse);
    }

    @Transactional(readOnly = true)
    public AdminTenantDetailResponse getById(String tenantId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));
        AdminTenantResponse response = toResponse(tenant);

        try {
            List<AdminTenantMemberResponse> members = membershipClient.getTeammatesByTenant(tenantId);
            if (members == null) {
                members = List.of();
            }
            AdminTenantMemberResponse owner = members.stream()
                    .filter(m -> "OWNER".equals(m.role()))
                    .findFirst()
                    .orElse(null);
            return new AdminTenantDetailResponse(response, members, owner, false);
        } catch (Exception e) {
            log.warn("Không lấy được danh sách thành viên của tenantId={} từ membership-service: {}",
                    tenantId, e.getMessage());
            return new AdminTenantDetailResponse(response, List.of(), null, true);
        }
    }

    @Transactional
    public AdminTenantResponse changeStatus(String tenantId, TenantStatus newStatus, String reason,
            AdminActor actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }
        if (newStatus == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "status is required");
        }
        if (!LOCK_TOGGLEABLE_STATUSES.contains(newStatus)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported status: " + newStatus);
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));

        TenantStatus previousStatus = tenant.getStatus();
        if (!LOCK_TOGGLEABLE_STATUSES.contains(previousStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Tenant is currently " + previousStatus + " and cannot be locked/unlocked here");
        }

        tenant.setStatus(newStatus);
        Tenant saved = tenantRepository.save(tenant);

        auditRecorder.record(actor,
                newStatus == TenantStatus.SUSPENDED ? TenantAdminAction.SUSPEND_TENANT : TenantAdminAction.ACTIVATE_TENANT,
                tenantId, previousStatus.name(), newStatus.name(), reason);

        cacheEvictor.evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + tenantId);
        cacheEvictor.evictAfterCommit(TenantCacheKeys.STATUS_PREFIX + tenantId);

        return toResponse(saved);
    }

    @Transactional
    public AdminTenantResponse updateQuota(String tenantId, TenantMode activeMode, String reason, AdminActor actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }
        if (activeMode == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "activeMode is required");
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));

        String valueBefore = "activeMode=" + tenant.getActiveMode();
        tenant.setActiveMode(activeMode);

        Tenant saved = tenantRepository.save(tenant);
        String valueAfter = "activeMode=" + saved.getActiveMode();

        auditRecorder.record(actor, TenantAdminAction.UPDATE_TENANT_QUOTA, tenantId,
                valueBefore, valueAfter, reason);

        cacheEvictor.evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + tenantId);

        return toResponse(saved);
    }

    @Transactional
    public AdminTenantResponse delete(String tenantId, String reason, AdminActor actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }

        TenantDeletionResult result = tenantService.scheduleForDeletion(tenantId);

        auditRecorder.record(actor, TenantAdminAction.DELETE_TENANT, tenantId,
                result.previousStatus().name(), TenantStatus.DELETING.name(), reason);

        return toResponse(result.tenant());
    }

    @Transactional
    public AdminTenantResponse restore(String tenantId, String reason, AdminActor actor) {
        if (reason == null || reason.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is required");
        }

        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found"));

        if (tenant.getStatus() == TenantStatus.DELETED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Restore window has expired; tenant is permanently deleted");
        }
        if (tenant.getDeletedAt() != null && !tenant.getDeletedAt().isAfter(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Restore window has expired; tenant is permanently deleted");
        }
        if (tenant.getStatus() != TenantStatus.DELETING) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Tenant is not scheduled for deletion");
        }

        tenant.setStatus(TenantStatus.ACTIVE);
        tenant.setDeleted(false);
        tenant.setDeletedAt(null);
        Tenant saved = tenantRepository.save(tenant);

        auditRecorder.record(actor, TenantAdminAction.RESTORE_TENANT, tenantId,
                TenantStatus.DELETING.name(), TenantStatus.ACTIVE.name(), reason);

        cacheEvictor.evictAfterCommit(TenantCacheKeys.CONFIG_PREFIX + tenantId);
        cacheEvictor.evictAfterCommit(TenantCacheKeys.STATUS_PREFIX + tenantId);

        return toResponse(saved);
    }

    private AdminTenantResponse toResponse(Tenant tenant) {
        TenantSubscriptionRepository subscriptionRepo = subscriptionRepositoryProvider.getIfAvailable();
        EntitlementService entitlementService = entitlementServiceProvider.getIfAvailable();

        String planCode = null;
        String planName = null;
        String subscriptionStatus = null;
        Integer maxAgents = null;
        Integer maxChannels = null;
        Integer maxKbSizeMb = null;

        if (subscriptionRepo != null) {
            TenantSubscription sub = subscriptionRepo.findByTenantId(tenant.getId()).orElse(null);
            if (sub != null) {
                subscriptionStatus = sub.getStatus().name();
                if (sub.getCurrentPlanVersion() != null && sub.getCurrentPlanVersion().getPlan() != null) {
                    planCode = sub.getCurrentPlanVersion().getPlan().getCode();
                    planName = sub.getCurrentPlanVersion().getPlan().getName();
                }
                if (entitlementService != null) {
                    ResolvedEntitlements resolved = entitlementService.resolve(tenant.getId());
                    if (planCode == null) {
                        planCode = resolved.planCode();
                    }
                    maxAgents = extractLimit(resolved, "MAX_AGENTS");
                    maxChannels = extractLimit(resolved, "MAX_CHANNELS");
                    maxKbSizeMb = extractLimit(resolved, "MAX_KB_SIZE_MB");
                }
            }
        }

        return AdminTenantResponse.from(
                tenant,
                planCode,
                planName,
                subscriptionStatus,
                maxAgents,
                maxChannels,
                maxKbSizeMb);
    }

    private Integer extractLimit(ResolvedEntitlements resolved, String key) {
        ResolvedEntitlements.QuotaValue quota = resolved.quotas().get(key);
        if (quota == null || quota.unlimited() || quota.limit() == null) {
            return null;
        }
        return Math.toIntExact(quota.limit());
    }

    private Specification<Tenant> filter(String query, TenantStatus status) {
        return (root, criteriaQuery, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (query != null && !query.isBlank()) {
                String pattern = "%" + query.trim().toLowerCase() + "%";
                predicates.add(cb.or(
                        cb.like(cb.lower(root.get("name")), pattern),
                        cb.like(cb.lower(root.get("slug")), pattern)));
            }
            if (status != null) {
                predicates.add(cb.equal(root.get("status"), status));
            }
            return cb.and(predicates.toArray(new Predicate[0]));
        };
    }
}
