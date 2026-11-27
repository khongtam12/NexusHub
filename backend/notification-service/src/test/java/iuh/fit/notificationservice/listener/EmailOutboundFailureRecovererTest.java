package iuh.fit.notificationservice.listener;

import iuh.fit.notificationservice.config.RabbitMQConfig;
import iuh.fit.notificationservice.dto.event.EmailSendFailedEvent;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.support.ListenerExecutionFailedException;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EmailOutboundFailureRecovererTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final EmailOutboundFailureRecoverer recoverer = new EmailOutboundFailureRecoverer(rabbitTemplate);

    private static Message message(String json) {
        return new Message(json.getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }

    private static Throwable failure(Message message) {
        return new ListenerExecutionFailedException("Listener failed",
                new IllegalStateException("SMTP 550 mailbox unavailable"), message);
    }

    @Test
    void exhaustedSendPublishesFailureAndRejectsWithoutRequeue() {
        Message message = message("""
                {"eventId":"ev-1","tenantId":"t1","conversationId":"c-1",
                 "senderId":"system:campaign:camp-1","mailboxConnectionId":"mb-1"}
                """);

        assertThatThrownBy(() -> recoverer.recover(message, failure(message)))
                .isInstanceOf(ListenerExecutionFailedException.class)
                .hasCauseInstanceOf(AmqpRejectAndDontRequeueException.class);

        ArgumentCaptor<EmailSendFailedEvent> captor = ArgumentCaptor.forClass(EmailSendFailedEvent.class);
        verify(rabbitTemplate).convertAndSend(eq(RabbitMQConfig.EMAIL_FAILED_QUEUE), captor.capture());
        EmailSendFailedEvent event = captor.getValue();
        assertThat(event.getOutboundEventId()).isEqualTo("ev-1");
        assertThat(event.getTenantId()).isEqualTo("t1");
        assertThat(event.getConversationId()).isEqualTo("c-1");
        assertThat(event.getSenderId()).isEqualTo("system:campaign:camp-1");
        assertThat(event.getMailboxConnectionId()).isEqualTo("mb-1");
        assertThat(event.getReason()).isEqualTo("SMTP 550 mailbox unavailable");
    }

    @Test
    void testSendWithoutConversationPublishesNothing() {
        Message message = message("{\"eventId\":\"ev-2\",\"tenantId\":\"t1\",\"conversationId\":null}");

        assertThatThrownBy(() -> recoverer.recover(message, failure(message)))
                .isInstanceOf(ListenerExecutionFailedException.class);

        verifyNoInteractions(rabbitTemplate);
    }

    @Test
    void unreadableBodyStillRejects() {
        Message message = message("not json");

        assertThatThrownBy(() -> recoverer.recover(message, failure(message)))
                .isInstanceOf(ListenerExecutionFailedException.class);

        verify(rabbitTemplate, never()).convertAndSend(anyString(), any(Object.class));
    }
}
