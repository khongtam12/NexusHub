package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Instant;

@Component
@Slf4j
public class SubscriptionEntitlementChangedListener {
    private final PlanEntitlementGuard guard;
    private final ObjectMapper objectMapper;
    private final OutboundCampaignRepository campaignRepository;
    private final ConversationSlaTargetRepository slaTargetRepository;

    public SubscriptionEntitlementChangedListener(PlanEntitlementGuard guard, ObjectMapper objectMapper) {
        this(guard, objectMapper, null, null);
    }

    public SubscriptionEntitlementChangedListener(PlanEntitlementGuard guard,
            ObjectMapper objectMapper,
            OutboundCampaignRepository campaignRepository) {
        this(guard, objectMapper, campaignRepository, null);
    }

    @Autowired
    public SubscriptionEntitlementChangedListener(PlanEntitlementGuard guard,
            ObjectMapper objectMapper,
            OutboundCampaignRepository campaignRepository,
            ConversationSlaTargetRepository slaTargetRepository) {
        this.guard = guard;
        this.objectMapper = objectMapper;
        this.campaignRepository = campaignRepository;
        this.slaTargetRepository = slaTargetRepository;
    }

    @RabbitListener(queues = "conversation.subscription.entitlements")
    public void onMessage(Message message) {
        try {
            JsonNode event = objectMapper.readTree(message.getBody());
            String tenantId = event.path("tenantId").asText(null);
            if (tenantId != null && !tenantId.isBlank()) {
                guard.invalidate(tenantId);
                Instant now = Instant.now();
                if (campaignRepository != null) {
                    PlanEntitlementGuard.FeatureCheckResult outboundCheck = guard.checkFeature(tenantId, "OUTBOUND");
                    if (outboundCheck == PlanEntitlementGuard.FeatureCheckResult.DENIED) {
                        int paused = campaignRepository.pauseScheduledByTenantId(tenantId, now);
                        if (paused > 0) {
                            log.info("Auto-paused {} scheduled/sending outbound campaign(s) for tenantId={} after entitlement change",
                                    paused, tenantId);
                        }
                    } else if (outboundCheck == PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE) {
                        log.warn("Deferring outbound campaign pause for tenantId={} because entitlements are temporarily unavailable",
                                tenantId);
                    }
                }
                if (slaTargetRepository != null) {
                    PlanEntitlementGuard.FeatureCheckResult slaCheck = guard.checkFeature(tenantId, "SLA_POLICIES");
                    if (slaCheck == PlanEntitlementGuard.FeatureCheckResult.DENIED) {
                        int cancelled = slaTargetRepository.cancelActiveByTenantId(tenantId, now);
                        if (cancelled > 0) {
                            log.info("Cancelled {} active SLA target(s) for tenantId={} after losing SLA_POLICIES entitlement",
                                    cancelled, tenantId);
                        }
                    } else if (slaCheck == PlanEntitlementGuard.FeatureCheckResult.UNAVAILABLE) {
                        log.warn("Deferring SLA target cancellation for tenantId={} because entitlements are temporarily unavailable",
                                tenantId);
                    }
                }
            }
        } catch (Exception exception) {
            log.warn("Could not process subscription entitlement event", exception);
        }
    }
}
