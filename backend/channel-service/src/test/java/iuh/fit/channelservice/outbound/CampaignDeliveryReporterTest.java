package iuh.fit.channelservice.outbound;

import iuh.fit.channelservice.config.RabbitMQConfig;
import iuh.fit.channelservice.dto.event.CampaignDeliveryFailedEvent;
import iuh.fit.channelservice.dto.event.MessageCreatedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;

import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class CampaignDeliveryReporterTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final CampaignDeliveryReporter reporter = new CampaignDeliveryReporter(rabbitTemplate);

    private static MessageCreatedEvent message(String senderId) {
        return MessageCreatedEvent.builder().messageId("m1").conversationId("conv-1").tenantId("t1")
                .senderType("AGENT").senderId(senderId).build();
    }

    @Test
    void campaignMessagePublishesFailureToQueue() {
        reporter.failed(message("system:campaign:camp-1"), CampaignFailureCode.BOT_BLOCKED,
                "Forbidden: bot was blocked by the user");

        ArgumentCaptor<CampaignDeliveryFailedEvent> event = ArgumentCaptor.forClass(CampaignDeliveryFailedEvent.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.CAMPAIGN_DELIVERY_FAILED_QUEUE), event.capture());
        assertThat(event.getValue().getMessageId()).isEqualTo("m1");
        assertThat(event.getValue().getConversationId()).isEqualTo("conv-1");
        assertThat(event.getValue().getTenantId()).isEqualTo("t1");
        assertThat(event.getValue().getSenderId()).isEqualTo("system:campaign:camp-1");
        assertThat(event.getValue().getReasonCode()).isEqualTo("BOT_BLOCKED");
        assertThat(event.getValue().getReason()).contains("blocked");
        assertThat(event.getValue().getEventId()).isNotBlank();
        assertThat(event.getValue().getFailedAt()).isNotNull();
    }

    @Test
    void agentBotOrUnknownSenderIsIgnored() {
        reporter.failed(message("agent-1"), CampaignFailureCode.DELIVERY_FAILED, "boom");
        reporter.failed(message(null), CampaignFailureCode.DELIVERY_FAILED, "boom");
        reporter.failed(null, CampaignFailureCode.DELIVERY_FAILED, "boom");

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void longReasonIsTruncated() {
        reporter.failed(message("system:campaign:camp-1"), null, "x".repeat(800));

        ArgumentCaptor<CampaignDeliveryFailedEvent> event = ArgumentCaptor.forClass(CampaignDeliveryFailedEvent.class);
        verify(rabbitTemplate).convertAndSend(anyString(), event.capture());
        assertThat(event.getValue().getReason()).hasSize(500);
        assertThat(event.getValue().getReasonCode()).isEqualTo("DELIVERY_FAILED");
    }

    @Test
    void wireFormatCarriesClassNameAndIsoTimestampForConversationService() {
        Message wire = new JacksonJsonMessageConverter().toMessage(CampaignDeliveryFailedEvent.builder()
                .eventId("e-1").messageId("m1").conversationId("conv-1").tenantId("t1")
                .senderId("system:campaign:camp-1").reasonCode("BOT_BLOCKED").reason("blocked")
                .failedAt(Instant.parse("2026-11-27T03:00:00Z")).build(), new MessageProperties());

        assertThat((String) wire.getMessageProperties().getHeader("__TypeId__"))
                .isEqualTo("iuh.fit.channelservice.dto.event.CampaignDeliveryFailedEvent");
        assertThat(new String(wire.getBody(), StandardCharsets.UTF_8))
                .contains("\"failedAt\":\"2026-11-27T03:00:00Z\"")
                .contains("\"senderId\":\"system:campaign:camp-1\"")
                .contains("\"reasonCode\":\"BOT_BLOCKED\"");
    }

    @Test
    void publishFailureDoesNotBreakDelivery() {
        doThrow(new AmqpException("broker down")).when(rabbitTemplate).convertAndSend(anyString(), any(Object.class));

        assertThatCode(() -> reporter.failed(message("system:campaign:camp-1"), CampaignFailureCode.DELIVERY_FAILED, "boom")).doesNotThrowAnyException();
    }
}
