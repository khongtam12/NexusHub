package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MessageServiceClient;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class ChatAwayMessageServiceTest {

    private static final Instant SATURDAY_NIGHT = Instant.parse("2026-11-28T15:00:00Z");
    private static final Instant MONDAY_MORNING = Instant.parse("2026-11-30T03:00:00Z");

    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final MessageServiceClient messageServiceClient = mock(MessageServiceClient.class);

    private ChatAwayMessageService serviceAt(Instant now) {
        return new ChatAwayMessageService(conversationRepository, new OfficeHoursEvaluator(), messageServiceClient,
                Clock.fixed(now, ZoneOffset.UTC), mock(PlatformTransactionManager.class));
    }

    private TeamInbox inbox(boolean awayEnabled, String message) {
        TeamInbox inbox = new TeamInbox("inbox-1");
        inbox.setOfficeHoursEnabled(true);
        inbox.setWorkingDays("MON,TUE,WED,THU,FRI");
        inbox.setStartTime("08:00");
        inbox.setEndTime("17:00");
        inbox.setTimezone("Asia/Ho_Chi_Minh");
        inbox.setAwayMessageEnabled(awayEnabled);
        inbox.setOutOfOfficeMessage(message);
        return inbox;
    }

    private Conversation conversation(String channelType, ConversationStatus status, TeamInbox inbox) {
        Conversation conversation = Conversation.builder()
                .id("conv-1")
                .tenantId("t-1")
                .channelType(channelType)
                .status(status)
                .inbox(inbox)
                .build();
        when(conversationRepository.findByIdWithInbox("conv-1")).thenReturn(Optional.of(conversation));
        return conversation;
    }

    @Test
    void sendsConfiguredMessageOutsideOfficeHours() {
        conversation("TELEGRAM", ConversationStatus.PENDING_AGENT, inbox(true, "Chúng tôi sẽ trả lời lúc 8h sáng."));
        when(conversationRepository.claimAwayMessage(eq("conv-1"), any(), any())).thenReturn(1);

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        ArgumentCaptor<OutboundMessageRequest> request = ArgumentCaptor.forClass(OutboundMessageRequest.class);
        verify(messageServiceClient).sendMessage(request.capture());
        assertThat(request.getValue().getContent()).isEqualTo("Chúng tôi sẽ trả lời lúc 8h sáng.");
        assertThat(request.getValue().getSenderType()).isEqualTo("BOT");
        assertThat(request.getValue().getSenderId()).isEqualTo(ChatAwayMessageService.SENDER_ID);
        assertThat(request.getValue().getDirection()).isEqualTo("OUTBOUND");
        assertThat(request.getValue().getPayload()).containsEntry("awayMessage", true);

        LocalDateTime now = LocalDateTime.ofInstant(SATURDAY_NIGHT, ZoneOffset.UTC);
        verify(conversationRepository).claimAwayMessage("conv-1", now, now.minusHours(12));
    }

    @Test
    void fallsBackToDefaultMessageWhenBlank() {
        conversation("WEB_WIDGET", ConversationStatus.AGENT_HANDLED, inbox(true, " "));
        when(conversationRepository.claimAwayMessage(eq("conv-1"), any(), any())).thenReturn(1);

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        ArgumentCaptor<OutboundMessageRequest> request = ArgumentCaptor.forClass(OutboundMessageRequest.class);
        verify(messageServiceClient).sendMessage(request.capture());
        assertThat(request.getValue().getContent()).isEqualTo(ChatAwayMessageService.DEFAULT_MESSAGE);
    }

    @Test
    void doesNotSendDuringOfficeHours() {
        conversation("TELEGRAM", ConversationStatus.PENDING_AGENT, inbox(true, null));

        serviceAt(MONDAY_MORNING).requestFor("conv-1");

        verify(conversationRepository, never()).claimAwayMessage(any(), any(), any());
        verifyNoInteractions(messageServiceClient);
    }

    @Test
    void doesNotSendForEmailConversation() {
        conversation("EMAIL", ConversationStatus.PENDING_AGENT, inbox(true, null));

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        verifyNoInteractions(messageServiceClient);
    }

    @Test
    void doesNotSendWhileBotHandlesConversation() {
        conversation("TELEGRAM", ConversationStatus.BOT_HANDLED, inbox(true, null));

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        verifyNoInteractions(messageServiceClient);
    }

    @Test
    void doesNotSendWhenAwayMessageDisabled() {
        conversation("TELEGRAM", ConversationStatus.PENDING_AGENT, inbox(false, "x"));

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        verifyNoInteractions(messageServiceClient);
    }

    @Test
    void doesNotSendAgainWithinResendInterval() {
        conversation("TELEGRAM", ConversationStatus.PENDING_AGENT, inbox(true, null));
        when(conversationRepository.claimAwayMessage(eq("conv-1"), any(), any())).thenReturn(0);

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        verifyNoInteractions(messageServiceClient);
    }

    @Test
    void sendFailureIsSwallowed() {
        conversation("TELEGRAM", ConversationStatus.PENDING_AGENT, inbox(true, null));
        when(conversationRepository.claimAwayMessage(eq("conv-1"), any(), any())).thenReturn(1);
        when(messageServiceClient.sendMessage(any())).thenThrow(new IllegalStateException("down"));

        serviceAt(SATURDAY_NIGHT).requestFor("conv-1");

        verify(messageServiceClient).sendMessage(any());
    }
}
