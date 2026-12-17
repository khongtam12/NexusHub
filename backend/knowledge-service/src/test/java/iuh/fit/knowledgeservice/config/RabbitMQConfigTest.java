package iuh.fit.knowledgeservice.config;

import iuh.fit.knowledgeservice.event.SubscriptionEntitlementChangedEvent;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

class RabbitMQConfigTest {

    @Test
    void convertsWorkspaceSubscriptionEntitlementEvent() {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader("__TypeId__", "iuh.fit.workspaceservice.event.SubscriptionEntitlementChangedEvent");
        Message message = new Message(
                "{\"tenantId\":\"tenant-1\",\"occurredAt\":\"2026-12-17T02:00:00Z\"}".getBytes(StandardCharsets.UTF_8),
                properties);

        Object converted = new RabbitMQConfig().jsonMessageConverter().fromMessage(message);

        assertThat(converted).isEqualTo(new SubscriptionEntitlementChangedEvent("tenant-1"));
    }
}
