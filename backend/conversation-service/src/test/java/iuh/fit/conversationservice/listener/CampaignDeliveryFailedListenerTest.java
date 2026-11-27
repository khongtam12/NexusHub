package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.config.RabbitMQConfig;
import iuh.fit.conversationservice.dto.event.CampaignDeliveryFailedEvent;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.support.converter.MessageConverter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CampaignDeliveryFailedListenerTest {

    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final CampaignDeliveryFailedListener listener = new CampaignDeliveryFailedListener(recipientRepository);

    private static CampaignDeliveryFailedEvent failed(String conversationId, String senderId, String reason) {
        return CampaignDeliveryFailedEvent.builder().eventId("f-1").messageId("m-1").tenantId("t1")
                .conversationId(conversationId).senderId(senderId).reason(reason).build();
    }

    @Test
    void campaignDeliveryFailureMarksRecipientFailed() {
        listener.handle(failed("c-1", "system:campaign:camp-1", "Forbidden: bot was blocked by the user"));

        verify(recipientRepository).markDeliveryFailed("c-1", "camp-1", "Forbidden: bot was blocked by the user");
    }

    @Test
    void nonCampaignSenderOrMissingConversationIsIgnored() {
        listener.handle(failed("c-1", "agent-1", "boom"));
        listener.handle(failed(null, "system:campaign:camp-1", "boom"));
        listener.handle(null);

        verifyNoInteractions(recipientRepository);
    }

    @Test
    void longOrMissingReasonIsNormalized() {
        listener.handle(failed("c-1", "system:campaign:camp-1", "x".repeat(800)));
        verify(recipientRepository).markDeliveryFailed(eq("c-1"), eq("camp-1"), argThat(error -> error.length() == 500));

        listener.handle(failed("c-2", "system:campaign:camp-1", null));
        verify(recipientRepository).markDeliveryFailed("c-2", "camp-1", "Channel delivery failed");
    }

    @Test
    void converterReadsEventPublishedByChannelService() {
        MessageConverter converter = new RabbitMQConfig().jsonMessageConverter();
        MessageProperties properties = new MessageProperties();
        properties.setContentType(MessageProperties.CONTENT_TYPE_JSON);
        properties.setHeader("__TypeId__", "iuh.fit.channelservice.dto.event.CampaignDeliveryFailedEvent");
        String body = """
                {"eventId":"e-1","messageId":"m-1","conversationId":"c-1","tenantId":"t1",
                 "senderId":"system:campaign:camp-1","reason":"blocked","failedAt":"2026-11-27T03:00:00Z"}
                """;

        Object converted = converter.fromMessage(new Message(body.getBytes(StandardCharsets.UTF_8), properties));

        assertThat(converted).isInstanceOf(CampaignDeliveryFailedEvent.class);
        CampaignDeliveryFailedEvent event = (CampaignDeliveryFailedEvent) converted;
        assertThat(event.getSenderId()).isEqualTo("system:campaign:camp-1");
        assertThat(event.getConversationId()).isEqualTo("c-1");
        assertThat(event.getFailedAt()).isEqualTo(Instant.parse("2026-11-27T03:00:00Z"));
    }
}
