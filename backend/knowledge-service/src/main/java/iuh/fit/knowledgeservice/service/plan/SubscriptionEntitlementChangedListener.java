package iuh.fit.knowledgeservice.service.plan;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class SubscriptionEntitlementChangedListener {
    private final PlanEntitlementGuard guard;
    private final ObjectMapper objectMapper = new ObjectMapper();

    public SubscriptionEntitlementChangedListener(PlanEntitlementGuard guard) {
        this.guard = guard;
    }

    @RabbitListener(queues = "knowledge.subscription.entitlements")
    public void onMessage(Message message) {
        try {
            JsonNode event = objectMapper.readTree(message.getBody());
            String tenantId = event.path("tenantId").asText(null);
            if (tenantId != null && !tenantId.isBlank())
                guard.invalidate(tenantId);
        } catch (Exception exception) {
            log.warn("Could not process subscription entitlement event", exception);
        }
    }
}
