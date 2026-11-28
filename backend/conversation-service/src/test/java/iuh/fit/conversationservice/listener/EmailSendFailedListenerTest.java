package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.EmailSendFailedEvent;
import iuh.fit.conversationservice.outbound.model.RecipientFailureReason;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class EmailSendFailedListenerTest {

    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final EmailSendFailedListener listener = new EmailSendFailedListener(recipientRepository);

    private static EmailSendFailedEvent failed(String conversationId, String senderId, String reason) {
        return EmailSendFailedEvent.builder().eventId("f-1").tenantId("t1").conversationId(conversationId)
                .senderId(senderId).reason(reason).build();
    }

    @Test
    void campaignEmailFailureMarksRecipientFailed() {
        listener.handle(failed("c-1", "system:campaign:camp-1", "SMTP 550 mailbox unavailable"));

        verify(recipientRepository).markFailedByConversation("c-1", "camp-1", "SMTP 550 mailbox unavailable",
                RecipientFailureReason.DELIVERY_FAILED);
    }

    @Test
    void agentReplyFailureIsIgnored() {
        listener.handle(failed("c-1", "agent-1", "boom"));

        verifyNoInteractions(recipientRepository);
    }

    @Test
    void eventWithoutConversationIsIgnored() {
        listener.handle(failed(null, "system:campaign:camp-1", "boom"));

        verifyNoInteractions(recipientRepository);
    }

    @Test
    void longOrMissingReasonIsNormalized() {
        listener.handle(failed("c-1", "system:campaign:camp-1", "x".repeat(800)));
        verify(recipientRepository).markFailedByConversation(eq("c-1"), eq("camp-1"),
                argThat(error -> error.length() == 500), eq(RecipientFailureReason.DELIVERY_FAILED));

        listener.handle(failed("c-2", "system:campaign:camp-1", null));
        verify(recipientRepository).markFailedByConversation("c-2", "camp-1", "Email delivery failed", RecipientFailureReason.DELIVERY_FAILED);
        verify(recipientRepository, times(2)).markFailedByConversation(anyString(), anyString(), anyString(), any());
    }
}
