package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.repository.ConversationSlaRepository;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class SlaBreachJob {

    private final ConversationSlaTargetRepository targetRepository;
    private final ConversationSlaRepository slaRepository;
    private final SlaRealtimePublisher realtimePublisher;
    private final SlaMapper mapper;
    private final Clock clock;
    private final PlanEntitlementGuard planEntitlementGuard;

    public SlaBreachJob(ConversationSlaTargetRepository targetRepository,
            ConversationSlaRepository slaRepository,
            SlaRealtimePublisher realtimePublisher,
            SlaMapper mapper,
            Clock clock) {
        this(targetRepository, slaRepository, realtimePublisher, mapper, clock, null);
    }

    @Autowired
    public SlaBreachJob(ConversationSlaTargetRepository targetRepository,
            ConversationSlaRepository slaRepository,
            SlaRealtimePublisher realtimePublisher,
            SlaMapper mapper,
            Clock clock,
            PlanEntitlementGuard planEntitlementGuard) {
        this.targetRepository = targetRepository;
        this.slaRepository = slaRepository;
        this.realtimePublisher = realtimePublisher;
        this.mapper = mapper;
        this.clock = clock;
        this.planEntitlementGuard = planEntitlementGuard;
    }

    @Scheduled(fixedDelayString = "${app.sla.breach-poll-ms:60000}")
    @Transactional
    public void markBreached() {
        Instant now = clock.instant();
        List<ConversationSlaTarget> overdue = targetRepository
                .findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus.ACTIVE, now);
        if (overdue.isEmpty()) {
            return;
        }

        Map<String, PlanEntitlementGuard.FeatureCheckResult> slaCheckByTenant = new HashMap<>();
        Map<String, String> conversations = new LinkedHashMap<>();
        int breachedCount = 0;
        int cancelledCount = 0;
        for (ConversationSlaTarget target : overdue) {
            PlanEntitlementGuard.FeatureCheckResult check = planEntitlementGuard == null
                    ? PlanEntitlementGuard.FeatureCheckResult.ALLOWED
                    : slaCheckByTenant.computeIfAbsent(
                            target.getTenantId(),
                            id -> planEntitlementGuard.checkFeature(id, "SLA_POLICIES"));
            if (check == PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE) {
                // Keep ACTIVE and retry on next poll when workspace-service is temporarily unreachable.
                continue;
            }
            if (check == PlanEntitlementGuard.FeatureCheckResult.DENIED) {
                // Cancel overdue ACTIVE targets for tenants confirmed to have lost SLA_POLICIES
                // so they do not stay stuck ACTIVE, starve the Top500 poll, or fire stale breaches on re-upgrade.
                target.setStatus(SlaTargetStatus.CANCELLED);
                target.setCompletedAt(now);
                targetRepository.save(target);
                cancelledCount++;
                continue;
            }
            target.setStatus(SlaTargetStatus.BREACHED);
            targetRepository.save(target);
            conversations.put(target.getConversationId(), target.getTenantId());
            breachedCount++;
        }
        if (cancelledCount > 0) {
            log.info("Cancelled {} overdue SLA target(s) for tenants without SLA_POLICIES entitlement", cancelledCount);
        }
        if (breachedCount == 0) {
            return;
        }
        conversations.forEach((conversationId, tenantId) -> slaRepository.findById(conversationId)
                .ifPresent(sla -> realtimePublisher.publish(tenantId, conversationId,
                        mapper.toResponse(sla,
                                targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId)))));
        log.info("Marked {} SLA targets as breached across {} conversations", breachedCount, conversations.size());
    }
}
