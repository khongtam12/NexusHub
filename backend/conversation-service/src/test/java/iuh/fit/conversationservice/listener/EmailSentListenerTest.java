package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.dto.event.EmailSentEvent;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.outbound.model.OutboundCampaign;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRepository;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

class EmailSentListenerTest {

    private static final Instant NOW = Instant.parse("2026-11-07T03:00:00Z");

    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final MessageSavePublisher publisher = mock(MessageSavePublisher.class);
    private final OutboundCampaignRecipientRepository recipientRepository = mock(OutboundCampaignRecipientRepository.class);
    private final OutboundCampaignRepository campaignRepository = mock(OutboundCampaignRepository.class);
    private final EmailSentListener listener = new EmailSentListener(conversationRepository, publisher,
            recipientRepository, campaignRepository, Clock.fixed(NOW, ZoneOffset.UTC));

    private static EmailSentEvent sent(String conversationId) {
        return sent(conversationId, "agent-1");
    }

    private static EmailSentEvent sent(String conversationId, String senderId) {
        return EmailSentEvent.builder().eventId("e-1").tenantId("t1").conversationId(conversationId)
                .senderId(senderId).providerMessageId("<m-1@shop.test>").build();
    }

    @Test
    void testSendWithoutConversationIsIgnored() {
        listener.handle(sent(null));

        verifyNoInteractions(conversationRepository, publisher, recipientRepository);
    }

    @Test
    void campaignConversationGetsThreadIdAndRecipientMarkedSent() {
        Conversation conversation = Conversation.builder().id("c-1").tenantId("t1").outboundCampaignId("camp-1").build();
        when(conversationRepository.findById("c-1")).thenReturn(Optional.of(conversation));
        when(campaignRepository.findById("camp-1"))
                .thenReturn(Optional.of(OutboundCampaign.builder().id("camp-1").name("Black Friday").build()));

        listener.handle(sent("c-1", "system:campaign:camp-1"));

        assertThat(conversation.getEmailThreadId()).isEqualTo("<m-1@shop.test>");
        verify(recipientRepository).markSentByConversation("c-1", NOW);
        verify(publisher).publish(any(), eq("Black Friday"));
    }

    @Test
    void regularConversationIsUnchanged() {
        Conversation conversation = Conversation.builder().id("c-2").tenantId("t1").emailThreadId("<old@x>").build();
        when(conversationRepository.findById("c-2")).thenReturn(Optional.of(conversation));

        listener.handle(sent("c-2"));

        assertThat(conversation.getEmailThreadId()).isEqualTo("<old@x>");
        verify(conversationRepository, never()).save(any());
        verifyNoInteractions(recipientRepository, campaignRepository);
        verify(publisher).publish(any(), isNull());
    }
}
