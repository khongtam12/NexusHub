package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class SubscriptionEntitlementChangedListener {
    private final PlanEntitlementGuard guard;
    private final ObjectMapper objectMapper;

    @RabbitListener(queues = "conversation.subscription.entitlements")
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
