package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationMetrics;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationMetricsRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ConversationMetricsServiceTest {

    private static final String ID = "conv-1";
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 10, 11, 1, 0);
    private static final LocalDateTime AT = LocalDateTime.of(2026, 10, 11, 2, 0);

    @Mock
    private ConversationMetricsRepository metricsRepository;

    @InjectMocks
    private ConversationMetricsService metricsService;

    private Conversation conversation(ConversationStatus status, String assignee) {
        return Conversation.builder()
                .id(ID)
                .tenantId("tenant-1")
                .status(status)
                .assignedAgentId(assignee)
                .createdAt(CREATED)
                .build();
    }

    private ConversationMetrics captureCreated() {
        ArgumentCaptor<ConversationMetrics> captor = ArgumentCaptor.forClass(ConversationMetrics.class);
        verify(metricsRepository).save(captor.capture());
        return captor.getValue();
    }

    private void existing() {
        when(metricsRepository.existsById(ID)).thenReturn(true);
    }

    @Test
    void creationAsBotHasNoHandoff() {
        Conversation conversation = conversation(ConversationStatus.BOT_HANDLED, null);

        metricsService.onTransition(conversation, null, null, StateTrigger.CUSTOMER_NEW_MESSAGE, AT);

        ConversationMetrics created = captureCreated();
        assertThat(created.getConversation()).isSameAs(conversation);
        assertThat(created.getTenantId()).isEqualTo("tenant-1");
        assertThat(created.getCreatedAt()).isEqualTo(CREATED);
        assertThat(created.getFirstHandoffAt()).isNull();
        assertThat(created.getFirstAssignedAt()).isNull();
    }

    @Test
    void creationWaitingForAgentStartsHandoffAtCreation() {
        metricsService.onTransition(conversation(ConversationStatus.PENDING_AGENT, null), null, null,
                StateTrigger.CUSTOMER_NEW_MESSAGE, AT);

        ConversationMetrics created = captureCreated();
        assertThat(created.getFirstHandoffAt()).isEqualTo(CREATED);
        assertThat(created.getFirstHandoffTrigger()).isEqualTo(StateTrigger.CUSTOMER_NEW_MESSAGE);
        assertThat(created.getFirstAssignedAt()).isNull();
    }

    @Test
    void creationWithAgentIsHandoffAndAssignment() {
        metricsService.onTransition(conversation(ConversationStatus.AGENT_HANDLED, "agent-1"), null, null,
                StateTrigger.AGENT_TAKE_OVER, AT);

        ConversationMetrics created = captureCreated();
        assertThat(created.getFirstHandoffAt()).isEqualTo(CREATED);
        assertThat(created.getFirstAssignedAt()).isEqualTo(CREATED);
    }

    @Test
    void creationIsSkippedWhenRowAlreadyExists() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.PENDING_AGENT, null), null, null,
                StateTrigger.CUSTOMER_NEW_MESSAGE, AT);

        verify(metricsRepository, never()).save(any());
    }

    @Test
    void transitionOfConversationWithoutRowIsIgnored() {
        metricsService.onTransition(conversation(ConversationStatus.RESOLVED, "agent-1"),
                ConversationStatus.AGENT_HANDLED, "agent-1", StateTrigger.AGENT_RESOLVE, AT);

        verify(metricsRepository).existsById(ID);
        verifyNoMoreInteractions(metricsRepository);
    }

    @Test
    void botHandsOffToQueue() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.PENDING_AGENT, null),
                ConversationStatus.BOT_HANDLED, null, StateTrigger.LOW_AI_CONFIDENCE, AT);

        verify(metricsRepository).markFirstHandoff(ID, AT, StateTrigger.LOW_AI_CONFIDENCE);
        verify(metricsRepository, never()).markFirstAssigned(anyString(), any());
        verify(metricsRepository, never()).markFirstResolved(anyString(), any());
    }

    @Test
    void agentTakesOverFromQueue() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.AGENT_HANDLED, "agent-1"),
                ConversationStatus.PENDING_AGENT, null, StateTrigger.AGENT_TAKE_OVER, AT);

        verify(metricsRepository).markFirstHandoff(ID, AT, StateTrigger.AGENT_TAKE_OVER);
        verify(metricsRepository).markFirstAssigned(ID, AT);
        verify(metricsRepository, never()).incrementTransfer(anyString());
    }

    @Test
    void reassigningToAnotherAgentCountsTransfer() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.AGENT_HANDLED, "agent-2"),
                ConversationStatus.AGENT_HANDLED, "agent-1", StateTrigger.AGENT_TAKE_OVER, AT);

        verify(metricsRepository).incrementTransfer(ID);
    }

    @Test
    void resolvingMarksFirstResolved() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.RESOLVED, "agent-1"),
                ConversationStatus.AGENT_HANDLED, "agent-1", StateTrigger.AGENT_RESOLVE, AT);

        verify(metricsRepository).markFirstResolved(ID, AT);
        verify(metricsRepository, never()).markFirstHandoff(anyString(), any(), any());
        verify(metricsRepository, never()).incrementReopen(anyString());
    }

    @Test
    void reopeningCountsReopen() {
        existing();

        metricsService.onTransition(conversation(ConversationStatus.BOT_HANDLED, null),
                ConversationStatus.RESOLVED, null, StateTrigger.CUSTOMER_NEW_MESSAGE, AT);

        verify(metricsRepository).incrementReopen(ID);
        verify(metricsRepository, never()).markFirstResolved(anyString(), any());
    }

    @Test
    void customerMessageCountsInbound() {
        existing();

        metricsService.onMessage(ID, "CUSTOMER", "contact-1", AT);

        verify(metricsRepository).incrementInboundMessages(ID);
        verify(metricsRepository, never()).markFirstAgentReply(anyString(), any(), any());
    }

    @Test
    void agentMessageCountsAndMarksFirstReply() {
        existing();

        metricsService.onMessage(ID, "AGENT", "agent-1", AT);

        verify(metricsRepository).incrementAgentMessages(ID);
        verify(metricsRepository).markFirstHandoff(ID, AT, StateTrigger.AGENT_TAKE_OVER);
        verify(metricsRepository).markFirstAgentReply(ID, AT, "agent-1");
    }

    @Test
    void automatedAgentMessageCountsAsBot() {
        existing();

        metricsService.onMessage(ID, "AGENT", "system:auto-reply", AT);

        verify(metricsRepository).incrementBotMessages(ID);
        verify(metricsRepository, never()).incrementAgentMessages(anyString());
        verify(metricsRepository, never()).markFirstAgentReply(anyString(), any(), any());
    }

    @Test
    void messageOfConversationWithoutRowIsIgnored() {
        metricsService.onMessage(ID, "AGENT", "agent-1", AT);

        verify(metricsRepository).existsById(ID);
        verifyNoMoreInteractions(metricsRepository);
    }
}
