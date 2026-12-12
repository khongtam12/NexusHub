package iuh.fit.workspaceservice.service.billing;

import iuh.fit.workspaceservice.client.ChannelUsageClient;
import iuh.fit.workspaceservice.client.ConversationUsageClient;
import iuh.fit.workspaceservice.client.KnowledgeUsageClient;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.QuotaViolation;
import iuh.fit.workspaceservice.model.billing.PlanQuotaLimit;
import iuh.fit.workspaceservice.model.billing.PlanVersion;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.billing.PlanQuotaLimitRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class PlanDowngradeQuotaValidator {
    private static final long BYTES_PER_MB = 1024L * 1024L;
    static final List<String> REQUIRED_QUOTAS = List.of(
            "MAX_KB_SIZE_MB",
            "MAX_AGENTS",
            "MAX_CHANNELS",
            "MAX_TEAM_INBOXES",
            "MAX_BRANDS");

    private final PlanQuotaLimitRepository quotaLimitRepository;
    private final BrandRepository brandRepository;
    private final MembershipClient membershipClient;
    private final ChannelUsageClient channelUsageClient;
    private final ConversationUsageClient conversationUsageClient;
    private final KnowledgeUsageClient knowledgeUsageClient;

    public List<QuotaViolation> validateForTargetPlan(String tenantId, PlanVersion targetVersion) {
        List<PlanQuotaLimit> targetLimits = quotaLimitRepository.findByPlanVersionId(targetVersion.getId());
        Map<String, PlanQuotaLimit> limitsByKey = targetLimits.stream()
                .filter(l -> l.getQuota() != null && l.getQuota().getQuotaKey() != null)
                .collect(Collectors.toMap(
                        l -> l.getQuota().getQuotaKey(),
                        Function.identity(),
                        (first, second) -> first));

        List<QuotaViolation> violations = new ArrayList<>();

        for (String quotaKey : REQUIRED_QUOTAS) {
            PlanQuotaLimit limit = limitsByKey.get(quotaKey);
            if (limit == null) {
                throw invalidQuotaConfig(targetVersion, quotaKey, "missing quota definition");
            }
            if (limit.isUnlimited()) {
                continue;
            }
            if (limit.getLimitValue() == null || limit.getLimitValue() < 0L) {
                throw invalidQuotaConfig(targetVersion, quotaKey, "invalid finite limit value");
            }

            long targetLimit = limit.getLimitValue();
            switch (quotaKey) {
                case "MAX_KB_SIZE_MB" -> checkKnowledgeStorage(tenantId, targetLimit, violations);
                case "MAX_AGENTS" -> checkCountQuota(
                        quotaKey, "Active teammates", "teammates",
                        fetchActiveAgentsOrFail(tenantId), targetLimit, violations);
                case "MAX_CHANNELS" -> checkCountQuota(
                        quotaKey, "Connected channels", "channels",
                        fetchConnectedChannelsOrFail(tenantId), targetLimit, violations);
                case "MAX_TEAM_INBOXES" -> checkCountQuota(
                        quotaKey, "Team inboxes", "inboxes",
                        fetchActiveTeamInboxesOrFail(tenantId), targetLimit, violations);
                case "MAX_BRANDS" -> checkCountQuota(
                        quotaKey, "Brands", "brands",
                        brandRepository.countByTenant_IdAndArchivedAtIsNull(tenantId), targetLimit, violations);
                default -> throw invalidQuotaConfig(targetVersion, quotaKey, "unsupported quota key");
            }
        }
        return violations;
    }

    /**
     * Best-effort usage summary for the Billing overview UI (non-blocking).
     */
    public Map<String, Long> collectSummaryUsage(String tenantId) {
        Map<String, Long> usage = new LinkedHashMap<>();
        usage.put("MAX_BRANDS", brandRepository.countByTenant_IdAndArchivedAtIsNull(tenantId));
        try {
            usage.put("MAX_AGENTS", fetchActiveAgentsOrFail(tenantId));
        } catch (RuntimeException e) {
            log.warn("Could not fetch teammates count for summary tenantId={}: {}", tenantId, e.getMessage());
        }
        try {
            usage.put("MAX_CHANNELS", fetchConnectedChannelsOrFail(tenantId));
        } catch (RuntimeException e) {
            log.warn("Could not fetch channels count for summary tenantId={}: {}", tenantId, e.getMessage());
        }
        try {
            usage.put("MAX_TEAM_INBOXES", fetchActiveTeamInboxesOrFail(tenantId));
        } catch (RuntimeException e) {
            log.warn("Could not fetch team inboxes count for summary tenantId={}: {}", tenantId, e.getMessage());
        }
        try {
            long usedBytes = fetchKnowledgeBytesOrFail(tenantId);
            usage.put("MAX_KB_SIZE_MB", bytesToCeilMb(usedBytes));
        } catch (RuntimeException e) {
            log.warn("Could not fetch knowledge storage usage for summary tenantId={}: {}", tenantId, e.getMessage());
        }
        return usage;
    }

    private void checkKnowledgeStorage(String tenantId, long targetLimitMb, List<QuotaViolation> violations) {
        long usedBytes = fetchKnowledgeBytesOrFail(tenantId);
        long limitBytes;
        try {
            limitBytes = Math.multiplyExact(targetLimitMb, BYTES_PER_MB);
        } catch (ArithmeticException ex) {
            return;
        }
        if (usedBytes > limitBytes) {
            long usedMb = bytesToCeilMb(usedBytes);
            long excessMb = Math.max(1L, usedMb - targetLimitMb);
            violations.add(new QuotaViolation(
                    "MAX_KB_SIZE_MB",
                    "Knowledge storage",
                    usedMb,
                    targetLimitMb,
                    excessMb,
                    "MB"));
        }
    }

    private static void checkCountQuota(
            String quotaKey,
            String label,
            String unit,
            long currentUsage,
            long targetLimit,
            List<QuotaViolation> violations) {
        if (currentUsage > targetLimit) {
            violations.add(new QuotaViolation(
                    quotaKey,
                    label,
                    currentUsage,
                    targetLimit,
                    currentUsage - targetLimit,
                    unit));
        }
    }

    private long fetchActiveAgentsOrFail(String tenantId) {
        try {
            List<AdminTenantMemberResponse> teammates = membershipClient.getTeammatesByTenant(tenantId);
            if (teammates == null) {
                throw unavailable("teammates", tenantId, "null response");
            }
            return teammates.stream()
                    .filter(m -> m.status() == null || "ACTIVE".equalsIgnoreCase(m.status()))
                    .count();
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable("teammates", tenantId, e.getMessage());
        }
    }

    private long fetchConnectedChannelsOrFail(String tenantId) {
        try {
            Map<String, Long> body = channelUsageClient.getUsage(tenantId);
            if (body == null || body.get("connectedChannels") == null) {
                throw unavailable("connected channels", tenantId, "missing connectedChannels");
            }
            return Math.max(0L, body.get("connectedChannels"));
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable("connected channels", tenantId, e.getMessage());
        }
    }

    private long fetchActiveTeamInboxesOrFail(String tenantId) {
        try {
            Map<String, Long> body = conversationUsageClient.getUsage(tenantId);
            if (body == null || body.get("activeTeamInboxes") == null) {
                throw unavailable("team inboxes", tenantId, "missing activeTeamInboxes");
            }
            return Math.max(0L, body.get("activeTeamInboxes"));
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable("team inboxes", tenantId, e.getMessage());
        }
    }

    private long fetchKnowledgeBytesOrFail(String tenantId) {
        try {
            Map<String, Long> body = knowledgeUsageClient.getStorageUsage(tenantId);
            if (body == null || body.get("usedBytes") == null) {
                throw unavailable("knowledge storage", tenantId, "missing usedBytes");
            }
            return Math.max(0L, body.get("usedBytes"));
        } catch (ResponseStatusException e) {
            throw e;
        } catch (RuntimeException e) {
            throw unavailable("knowledge storage", tenantId, e.getMessage());
        }
    }

    static long bytesToCeilMb(long bytes) {
        if (bytes <= 0L) {
            return 0L;
        }
        return (bytes + BYTES_PER_MB - 1L) / BYTES_PER_MB;
    }

    private static ResponseStatusException unavailable(String resource, String tenantId, String cause) {
        log.warn("Fail-closed quota verification failed for {} tenantId={}: {}", resource, tenantId, cause);
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "USAGE_VERIFICATION_UNAVAILABLE: Cannot verify current " + resource
                        + " usage right now. Please try again.");
    }

    private static ResponseStatusException invalidQuotaConfig(PlanVersion version, String quotaKey, String reason) {
        String versionId = version != null ? version.getId() : "unknown";
        log.error("Fail-closed invalid plan quota config planVersionId={} quotaKey={}: {}", versionId, quotaKey,
                reason);
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "PLAN_QUOTA_CONFIG_INVALID: Target plan is missing valid quota configuration for " + quotaKey);
    }
}
