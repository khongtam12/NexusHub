package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.repository.ConversationMentionRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.service.ConversationMetricsService;
import iuh.fit.conversationservice.service.ConversationTransitionRecorder;
import iuh.fit.conversationservice.service.SlaClockService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.connection.Message;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class RedisMessageSubscriberTransitionTest {

    @Mock
    private ConversationRepository conversationRepository;
    @Mock
    private ConversationMentionRepository conversationMentionRepository;
    @Mock
    private ConversationTransitionRecorder transitionRecorder;
    @Mock
    private ConversationMetricsService metricsService;
    @Mock
    private SlaClockService slaClockService;
    @Mock
    private iuh.fit.conversationservice.service.TicketAutomationService ticketAutomationService;

    @Mock
    private OutboundCampaignRecipientRepository campaignRecipientRepository;

    @Mock
    private iuh.fit.conversationservice.service.ChatAwayMessageService chatAwayMessageService;

    private RedisMessageSubscriber subscriber;

    @BeforeEach
    void setUp() {
        subscriber = new RedisMessageSubscriber(conversationRepository, conversationMentionRepository,
                transitionRecorder, metricsService, slaClockService, ticketAutomationService,
                campaignRecipientRepository, chatAwayMessageService);
        when(conversationRepository.save(any(Conversation.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private Conversation conversation(String assignee, Boolean selfAssignOnReply) {
        TeamInbox inbox = new TeamInbox("inbox-1");
        inbox.setSelfAssignOnReply(selfAssignOnReply);
        Conversation conversation = Conversation.builder()
                .id("conv-1")
                .status(ConversationStatus.PENDING_AGENT)
                .assignedAgentId(assignee)
                .inbox(inbox)
                .unreadCount(0)
                .build();
        when(conversationRepository.findByIdWithInbox("conv-1")).thenReturn(Optional.of(conversation));
        return conversation;
    }

    private Message agentReply() {
        return agentReply("agent-1");
    }

    private Message agentReply(String senderId) {
        String json = """
                {"messageId":"msg-1","conversationId":"conv-1","content":"hello","senderType":"AGENT",
                 "senderId":"%s","direction":"OUTBOUND","messageType":"TEXT",
                 "sentAt":"2026-10-11T03:00:00Z","isInternal":false}
                """.formatted(senderId);
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));
        return message;
    }

    @Test
    void nonInternalMessageUpdatesSlaWithEventSentAt() {
        Conversation conversation = conversation("agent-9", true);

        subscriber.onMessage(agentReply(), null);

        verify(slaClockService).onMessage(same(conversation), eq("AGENT"), eq("agent-1"),
                eq(Instant.parse("2026-10-11T03:00:00Z")));
    }

    @Test
    void internalNoteDoesNotUpdateSla() {
        conversation("agent-9", true);
        String json = """
                {"messageId":"msg-2","conversationId":"conv-1","content":"note","senderType":"AGENT",
                 "senderId":"agent-1","direction":"INTERNAL","messageType":"TEXT",
                 "sentAt":"2026-10-11T03:00:00Z","isInternal":true}
                """;
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));

        subscriber.onMessage(message, null);

        verify(slaClockService, never()).onMessage(any(), any(), any(), any());
    }

    @Test
    void automatedReplyDoesNotSelfAssign() {
        Conversation conversation = conversation(null, true);

        subscriber.onMessage(agentReply("system:auto-reply"), null);

        assertThat(conversation.getAssignedAgentId()).isNull();
        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        verify(transitionRecorder, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void campaignMessageDoesNotSelfAssignOrMarkReply() {
        Conversation conversation = conversation(null, true);

        subscriber.onMessage(agentReply("system:campaign:camp-1"), null);

        assertThat(conversation.getAssignedAgentId()).isNull();
        verify(campaignRecipientRepository, never()).markReplied(any(), any());
    }

    @Test
    void customerMessageMarksCampaignReply() {
        conversation(null, true);
        String json = """
                {"messageId":"msg-3","conversationId":"conv-1","content":"ok","senderType":"CUSTOMER",
                 "senderId":"contact-1","direction":"INBOUND","messageType":"TEXT",
                 "sentAt":"2026-10-11T03:00:00Z","isInternal":false}
                """;
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));

        subscriber.onMessage(message, null);

        verify(campaignRecipientRepository).markReplied(eq("conv-1"), any());
    }

    @Test
    void customerMessageRequestsAwayMessage() {
        conversation(null, true);
        String json = """
                {"messageId":"msg-4","conversationId":"conv-1","content":"hi","senderType":"CUSTOMER",
                 "senderId":"contact-1","direction":"INBOUND","messageType":"TEXT",
                 "sentAt":"2026-10-11T03:00:00Z","isInternal":false}
                """;
        Message message = mock(Message.class);
        when(message.getBody()).thenReturn(json.getBytes(StandardCharsets.UTF_8));
        doThrow(new IllegalStateException("message-service down")).when(chatAwayMessageService).requestFor("conv-1");

        subscriber.onMessage(message, null);

        verify(chatAwayMessageService).requestFor("conv-1");
        verify(slaClockService).onMessage(any(), eq("CUSTOMER"), eq("contact-1"), any());
    }

    @Test
    void agentReplyDoesNotRequestAwayMessage() {
        conversation(null, true);

        subscriber.onMessage(agentReply(), null);

        verify(chatAwayMessageService, never()).requestFor(any());
    }

    @Test
    void selfAssignOnReplyRecordsTakeOver() {
        Conversation conversation = conversation(null, true);

        subscriber.onMessage(agentReply(), null);

        assertThat(conversation.getAssignedAgentId()).isEqualTo("agent-1");
        verify(transitionRecorder).record(same(conversation), eq(ConversationStatus.PENDING_AGENT), isNull(),
                eq(StateTrigger.AGENT_TAKE_OVER), eq("self_assign_on_reply"));
    }

    @Test
    void noTransitionWhenSelfAssignDisabled() {
        conversation(null, false);

        subscriber.onMessage(agentReply(), null);

        verify(transitionRecorder, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void noTransitionWhenAlreadyAssigned() {
        conversation("agent-9", true);

        subscriber.onMessage(agentReply(), null);

        verify(transitionRecorder, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void nonInternalMessageUpdatesMessageMetricsWithUtcSentAt() {
        conversation("agent-9", true);

        subscriber.onMessage(agentReply(), null);

        verify(metricsService).onMessage("conv-1", "AGENT", "agent-1",
                LocalDateTime.of(2026, 10, 11, 3, 0));
    }
    @Test
    void agentReplyDoesNotReopenResolvedConversation() {
        Conversation conversation = conversation(null, true);
        conversation.setStatus(ConversationStatus.RESOLVED);

        subscriber.onMessage(agentReply(), null);

        assertThat(conversation.getStatus()).isEqualTo(ConversationStatus.RESOLVED);
        assertThat(conversation.getAssignedAgentId()).isNull();
        verify(transitionRecorder, never()).record(any(), any(), any(), any(), any());
    }

    @Test
    void retriesWithFreshConversationWhenStatusChangedConcurrently() {
        Conversation stale = Conversation.builder().id("conv-1").status(ConversationStatus.AGENT_HANDLED)
                .assignedAgentId("agent-1").unreadCount(0).build();
        Conversation fresh = Conversation.builder().id("conv-1").status(ConversationStatus.RESOLVED)
                .assignedAgentId("agent-1").unreadCount(0).build();
        when(conversationRepository.findByIdWithInbox("conv-1"))
                .thenReturn(Optional.of(stale), Optional.of(fresh));
        when(conversationRepository.save(same(stale)))
                .thenThrow(new ObjectOptimisticLockingFailureException(Conversation.class, "conv-1"));
        when(conversationRepository.save(same(fresh))).thenReturn(fresh);

        subscriber.onMessage(agentReply(), null);

        assertThat(fresh.getStatus()).isEqualTo(ConversationStatus.RESOLVED);
        assertThat(fresh.getLastMessageContent()).isEqualTo("hello");
        verify(conversationRepository, times(2)).findByIdWithInbox("conv-1");
        verify(slaClockService).onMessage(same(fresh), eq("AGENT"), eq("agent-1"), any());
    }
}
