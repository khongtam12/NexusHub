package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.dto.response.AdminTenantSubscriptionResponse;
import iuh.fit.workspaceservice.dto.response.SubscriptionChangeResponse;
import iuh.fit.workspaceservice.model.billing.SubscriptionAccessMode;
import iuh.fit.workspaceservice.model.billing.SubscriptionChange;
import iuh.fit.workspaceservice.model.billing.SubscriptionChangeStatus;
import iuh.fit.workspaceservice.model.billing.SubscriptionStatus;
import iuh.fit.workspaceservice.model.billing.TenantSubscription;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.repository.billing.SubscriptionChangeRepository;
import iuh.fit.workspaceservice.repository.billing.TenantSubscriptionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AdminSubscriptionService {

        private record QuotaMeta(String key, String label, String unit) {
        }

        private static final List<QuotaMeta> DISPLAY_QUOTAS = List.of(
                        new QuotaMeta("MAX_AGENTS", "Active teammates", "teammates"),
                        new QuotaMeta("MAX_BRANDS", "Brands", "brands"),
                        new QuotaMeta("MAX_TEAM_INBOXES", "Team inboxes", "inboxes"),
                        new QuotaMeta("MAX_CHANNELS", "Connected channels", "channels"),
                        new QuotaMeta("MAX_KB_SIZE_MB", "Knowledge storage", "MB"));

        private final TenantRepository tenantRepository;
        private final TenantSubscriptionRepository subscriptionRepository;
        private final SubscriptionChangeRepository changeRepository;
        private final EntitlementService entitlementService;
        private final PlanDowngradeQuotaValidator quotaValidator;

        @Transactional(readOnly = true)
        public AdminTenantSubscriptionResponse getSubscription(String tenantId) {
                if (!tenantRepository.existsById(tenantId)) {
                        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Tenant not found");
                }

                Optional<TenantSubscription> optionalSubscription = subscriptionRepository.findByTenantId(tenantId);
                if (optionalSubscription.isEmpty()) {
                        return AdminTenantSubscriptionResponse.notConfigured(tenantId);
                }

                TenantSubscription subscription = optionalSubscription.get();
                ResolvedEntitlements resolved = entitlementService.resolve(tenantId);
                SubscriptionAccessMode accessMode = resolved.accessMode();
                String effectiveStatus = resolveEffectiveStatus(subscription.getStatus(), accessMode);

                SubscriptionChange scheduledEntity = changeRepository
                                .findFirstByTenantSubscriptionTenantIdAndStatusOrderByRequestedAtDesc(
                                                tenantId, SubscriptionChangeStatus.SCHEDULED)
                                .orElse(null);
                SubscriptionChangeResponse scheduledChange = scheduledEntity == null ? null
                                : toChangeResponse(scheduledEntity);

                String scheduledPlanCode = scheduledEntity != null && scheduledEntity.getTargetPlanVersion() != null
                                ? scheduledEntity.getTargetPlanVersion().getPlan().getCode()
                                : (subscription.getScheduledPlanVersion() != null
                                                ? subscription.getScheduledPlanVersion().getPlan().getCode()
                                                : null);

                var version = subscription.getCurrentPlanVersion();
                var overview = new AdminTenantSubscriptionResponse.Overview(
                                subscription.getId(),
                                tenantId,
                                version.getPlan().getCode(),
                                version.getPlan().getName(),
                                version.getVersionNumber(),
                                subscription.getStatus().name(),
                                effectiveStatus,
                                subscription.getBillingCycle(),
                                subscription.getTrialStartedAt(),
                                subscription.getTrialEndsAt(),
                                subscription.getTrialConsumedAt(),
                                subscription.getCurrentPeriodStart(),
                                subscription.getCurrentPeriodEnd(),
                                subscription.isCancelAtPeriodEnd(),
                                scheduledPlanCode);

                Map<String, Long> usageMap = quotaValidator.collectSummaryUsage(tenantId);
                List<AdminTenantSubscriptionResponse.QuotaItem> quotaItems = new ArrayList<>();
                for (QuotaMeta meta : DISPLAY_QUOTAS) {
                        ResolvedEntitlements.QuotaValue quotaValue = resolved.quotas().get(meta.key());
                        boolean unlimited = quotaValue != null && quotaValue.unlimited();
                        Long limit = quotaValue != null ? quotaValue.limit() : null;
                        boolean available = usageMap.containsKey(meta.key());
                        Long used = available ? usageMap.get(meta.key()) : null;
                        boolean exceeded = available && !unlimited && limit != null && used != null && used > limit;
                        quotaItems.add(new AdminTenantSubscriptionResponse.QuotaItem(
                                        meta.key(),
                                        meta.label(),
                                        meta.unit(),
                                        used,
                                        limit,
                                        unlimited,
                                        available,
                                        exceeded));
                }

                return new AdminTenantSubscriptionResponse(
                                true,
                                tenantId,
                                effectiveStatus,
                                accessMode.name(),
                                overview,
                                scheduledChange,
                                quotaItems);
        }

        private String resolveEffectiveStatus(SubscriptionStatus storedStatus, SubscriptionAccessMode accessMode) {
                if (accessMode == SubscriptionAccessMode.EXPIRED_RECOVERY
                                && storedStatus != SubscriptionStatus.EXPIRED
                                && storedStatus != SubscriptionStatus.CANCELED) {
                        return SubscriptionStatus.EXPIRED.name();
                }
                return storedStatus.name();
        }

        private SubscriptionChangeResponse toChangeResponse(SubscriptionChange change) {
                var target = change.getTargetPlanVersion();
                return new SubscriptionChangeResponse(
                                change.getId(),
                                target.getPlan().getCode(),
                                target.getVersionNumber(),
                                change.getTargetBillingCycle(),
                                change.getChangeType(),
                                change.getStatus(),
                                change.getEffectiveAt(),
                                change.getRequestedByUserId(),
                                change.getRequestedAt());
        }
}
