package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.request.SaveEmailMessageRequest;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.TeamInboxRepository;
import iuh.fit.conversationservice.service.ConversationTransitionRecorder;
import iuh.fit.conversationservice.service.EmailAutoReplyService;
import iuh.fit.conversationservice.service.TicketService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class EmailInboundListenerTicketTest {

    private static final Map<String, Object> CONFIG = Map.of("convertToTickets", true, "defaultTicketType", "tt-1");

    private final ConversationRepository conversationRepository = mock(ConversationRepository.class);
    private final TeamInboxRepository teamInboxRepository = mock(TeamInboxRepository.class);
    private final ChannelClient channelClient = mock(ChannelClient.class);
    private final ContactServiceClient contactServiceClient = mock(ContactServiceClient.class);
    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);
    private final EmailAutoReplyService autoReplyService = mock(EmailAutoReplyService.class);
    private final ConversationTransitionRecorder transitionRecorder = mock(ConversationTransitionRecorder.class);
    private final TicketService ticketService = mock(TicketService.class);
    private final EmailInboundListener listener = new EmailInboundListener(conversationRepository, teamInboxRepository,
            channelClient, contactServiceClient, rabbitTemplate, autoReplyService, transitionRecorder, ticketService);

    @BeforeEach
    void setUp() {
        when(channelClient.verifyEmailChannel("support@acme.test")).thenReturn(ResponseEntity.ok(
                EmailChannelVerificationResponse.builder().channelId("ch-1").valid(true).isActive(true)
                        .tenantId("t-1").channelType("EMAIL").config(CONFIG).build()));
        when(contactServiceClient.getOrCreateEmailContact(any(), any(), any())).thenReturn("contact-1");
        when(conversationRepository.save(any())).thenAnswer(inv -> {
            Conversation c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId("c-new");
            }
            return c;
        });
    }

    private static EmailInboundEvent email(String threadId) {
        return EmailInboundEvent.builder().tenantId("t-1").channelId("ch-1").to("support@acme.test")
                .from("Khách <khach@example.com>").fromAddress("khach@example.com")
                .subject("Yêu cầu hoàn tiền đơn A123").textBody("...").messageId("<m-1@example.com>")
                .threadId(threadId).receivedAt(Instant.parse("2026-11-02T03:00:00Z")).build();
    }

    @Test
    void emailOpeningNewConversationCreatesTicketFromChannelConfig() {
        listener.handle(email(null));

        verify(ticketService).createFromInboundEmail(argThat(c -> "c-new".equals(c.getId())), eq(CONFIG),
                eq("Yêu cầu hoàn tiền đơn A123"));
        verify(rabbitTemplate).convertAndSend(eq("message:email-save-topic"), any(SaveEmailMessageRequest.class));
    }

    @Test
    void replyOnExistingConversationDoesNotCreateTicket() {
        Conversation existing = Conversation.builder().id("c-old").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.AGENT_HANDLED).unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(existing));

        listener.handle(email("thread-1"));

        verifyNoInteractions(ticketService);
        verify(rabbitTemplate).convertAndSend(eq("message:email-save-topic"), any(SaveEmailMessageRequest.class));
    }

    @Test
    void replyToClosedCampaignConversationReopensItIntoQueue() {
        Conversation campaignConversation = Conversation.builder().id("c-camp").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.RESOLVED).closedAt(LocalDateTime.of(2026, 11, 1, 9, 0))
                .outboundCampaignId("camp-1").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(campaignConversation));

        listener.handle(email("thread-1"));

        assertThat(campaignConversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(campaignConversation.getClosedAt()).isNull();
        verify(transitionRecorder).record(same(campaignConversation), eq(ConversationStatus.RESOLVED), isNull(),
                eq(StateTrigger.CUSTOMER_NEW_MESSAGE), any());
    }

    @Test
    void replyToClosedRegularConversationReopensItByDefault() {
        Conversation regular = Conversation.builder().id("c-reg").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.RESOLVED).closedAt(LocalDateTime.of(2026, 11, 1, 9, 0))
                .unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(regular));

        listener.handle(email("thread-1"));

        assertThat(regular.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(regular.getClosedAt()).isNull();
        verify(transitionRecorder).record(same(regular), eq(ConversationStatus.RESOLVED), isNull(),
                eq(StateTrigger.CUSTOMER_NEW_MESSAGE), any());
        verifyNoInteractions(ticketService);
    }

    @Test
    void reopenedConversationKeepsAssigneeAndGoesBackToAgent() {
        Conversation assigned = Conversation.builder().id("c-asg").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.RESOLVED).assignedAgentId("agent-1").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(assigned));

        listener.handle(email("thread-1"));

        assertThat(assigned.getStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(assigned.getAssignedAgentId()).isEqualTo("agent-1");
    }

    @Test
    void createNewPolicyStartsFreshConversationAndTicket() {
        useConfig(Map.of("convertToTickets", true, "defaultTicketType", "tt-1",
                "replyClosedConversationPolicy", "CREATE_NEW"));
        Conversation regular = Conversation.builder().id("c-reg").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.RESOLVED).unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(regular));

        listener.handle(email("thread-1"));

        assertThat(regular.getStatus()).isEqualTo(ConversationStatus.RESOLVED);
        verify(conversationRepository, atLeastOnce()).save(argThat(c -> "c-new".equals(c.getId())
                && "thread-1".equals(c.getEmailThreadId())
                && c.getStatus() == ConversationStatus.PENDING_AGENT));
        verify(ticketService).createFromInboundEmail(argThat(c -> "c-new".equals(c.getId())), any(), any());
    }

    @Test
    void createNewPolicyStillReopensCampaignConversation() {
        useConfig(Map.of("replyClosedConversationPolicy", "CREATE_NEW"));
        Conversation campaignConversation = Conversation.builder().id("c-camp").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.RESOLVED).outboundCampaignId("camp-1").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(campaignConversation));

        listener.handle(email("thread-1"));

        assertThat(campaignConversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        verifyNoInteractions(ticketService);
    }

    private void useConfig(Map<String, Object> config) {
        when(channelClient.verifyEmailChannel("support@acme.test")).thenReturn(ResponseEntity.ok(
                EmailChannelVerificationResponse.builder().channelId("ch-1").valid(true).isActive(true)
                        .tenantId("t-1").channelType("EMAIL").config(config).build()));
    }

    @Test
    void ticketFailureDoesNotBreakEmailProcessing() {
        when(ticketService.createFromInboundEmail(any(), any(), any())).thenThrow(new IllegalStateException("db down"));

        listener.handle(email(null));

        verify(rabbitTemplate).convertAndSend(eq("message:email-save-topic"), any(SaveEmailMessageRequest.class));
        verify(rabbitTemplate, never()).convertAndSend(eq("email.processing.failed"), any(Object.class));
    }

    @Test
    void splitOnSubjectChangeStartsNewConversationWhenThreadSubjectChanges() {
        useConfig(Map.of("convertToTickets", true, "defaultTicketType", "tt-1",
                "splitConversationsOnSubjectChange", true));
        Conversation existing = Conversation.builder().id("c-old").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.AGENT_HANDLED).emailSubject("Hỏi về gói Pro").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(existing));

        listener.handle(email("thread-1"));

        verify(conversationRepository, atLeastOnce()).save(argThat(c -> "c-new".equals(c.getId())
                && "Yêu cầu hoàn tiền đơn A123".equals(c.getEmailSubject())));
        verify(ticketService).createFromInboundEmail(argThat(c -> "c-new".equals(c.getId())), any(),
                eq("Yêu cầu hoàn tiền đơn A123"));
    }

    @Test
    void splitOnSubjectChangeKeepsSameConversationForReplyPrefix() {
        useConfig(Map.of("convertToTickets", true, "defaultTicketType", "tt-1",
                "splitConversationsOnSubjectChange", true));
        Conversation existing = Conversation.builder().id("c-old").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.AGENT_HANDLED).emailSubject("Yêu cầu hoàn tiền đơn A123").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(existing));

        EmailInboundEvent reply = EmailInboundEvent.builder().tenantId("t-1").channelId("ch-1").to("support@acme.test")
                .from("Khách <khach@example.com>").fromAddress("khach@example.com")
                .subject("Re: Fwd:   Yêu cầu hoàn tiền đơn A123").textBody("...").messageId("<m-2@example.com>")
                .threadId("thread-1").receivedAt(Instant.parse("2026-11-02T03:05:00Z")).build();

        listener.handle(reply);

        verifyNoInteractions(ticketService);
        verify(conversationRepository, never()).save(argThat(c -> "c-new".equals(c.getId())));
    }

    @Test
    void splitOnSubjectChangeCreatesNewConversationInsteadOfMergingDifferentActiveSubject() {
        useConfig(Map.of("splitConversationsOnSubjectChange", true));
        Conversation active = Conversation.builder().id("c-active").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.AGENT_HANDLED).emailSubject("Lỗi đăng nhập").unreadCount(0).build();
        when(conversationRepository.findActiveConversationsByContactIdAndChannelTypeAndChannelId(
                "t-1", "contact-1", "EMAIL", "ch-1")).thenReturn(List.of(active));

        listener.handle(email(null));

        verify(conversationRepository, atLeastOnce()).save(argThat(c -> "c-new".equals(c.getId())
                && "Yêu cầu hoàn tiền đơn A123".equals(c.getEmailSubject())));
    }

    @Test
    void defaultBehaviorMergesThreadEvenWhenSubjectChanges() {
        Conversation existing = Conversation.builder().id("c-old").tenantId("t-1").channelType("EMAIL")
                .status(ConversationStatus.AGENT_HANDLED).emailSubject("Hỏi về gói Pro").unreadCount(0).build();
        when(conversationRepository.findEmailConversationsByThreadIdAndChannelId("t-1", "thread-1", "ch-1"))
                .thenReturn(List.of(existing));

        listener.handle(email("thread-1"));

        verifyNoInteractions(ticketService);
        verify(conversationRepository, never()).save(argThat(c -> "c-new".equals(c.getId())));
    }

    @Test
    void rollbackDoesNotPublishEmailSaveEvent() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            listener.handle(email(null));
            verify(rabbitTemplate, never()).convertAndSend(eq("message:email-save-topic"), any(Object.class));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
        verify(rabbitTemplate, never()).convertAndSend(eq("message:email-save-topic"), any(Object.class));
    }

    @Test
    void commitPublishesEmailSaveEventAfterTransactionCommits() {
        TransactionSynchronizationManager.initSynchronization();
        try {
            listener.handle(email(null));
            verify(rabbitTemplate, never()).convertAndSend(eq("message:email-save-topic"), any(Object.class));
            for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
                sync.afterCommit();
            }
            verify(rabbitTemplate).convertAndSend(eq("message:email-save-topic"), any(SaveEmailMessageRequest.class));
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }
}
