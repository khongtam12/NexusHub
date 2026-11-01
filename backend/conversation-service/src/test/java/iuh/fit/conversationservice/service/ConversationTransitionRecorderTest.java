package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStateTransition;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationStateTransitionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ConversationTransitionRecorderTest {

    @Mock
    private ConversationStateTransitionRepository transitionRepository;
    @Mock
    private ConversationMetricsService metricsService;

    @InjectMocks
    private ConversationTransitionRecorder recorder;

    private Conversation conversation(ConversationStatus status, String assignee) {
        return Conversation.builder()
                .id("conv-1")
                .status(status)
                .assignedAgentId(assignee)
                .build();
    }

    private ConversationStateTransition captureSaved() {
        ArgumentCaptor<ConversationStateTransition> captor =
                ArgumentCaptor.forClass(ConversationStateTransition.class);
        verify(transitionRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void skipsWhenNeitherStatusNorAssigneeChanged() {
        recorder.record(conversation(ConversationStatus.AGENT_HANDLED, "agent-1"),
                ConversationStatus.AGENT_HANDLED, "agent-1", StateTrigger.AGENT_TAKE_OVER, null);

        verify(transitionRepository, never()).save(any());
        verify(metricsService, never()).onTransition(any(), any(), any(), any(), any());
    }

    @Test
    void treatsBlankAndNullAssigneeAsTheSame() {
        recorder.record(conversation(ConversationStatus.PENDING_AGENT, null),
                ConversationStatus.PENDING_AGENT, " ", StateTrigger.AGENT_RETURN_TO_QUEUE, null);

        verify(transitionRepository, never()).save(any());
    }

    @Test
    void recordsWhenOnlyAssigneeChanged() {
        Conversation saved = conversation(ConversationStatus.AGENT_HANDLED, "agent-2");

        recorder.record(saved, ConversationStatus.AGENT_HANDLED, "agent-1",
                StateTrigger.AGENT_TAKE_OVER, "manual_assign");

        ConversationStateTransition transition = captureSaved();
        assertThat(transition.getConversation()).isSameAs(saved);
        assertThat(transition.getFromStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(transition.getToStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(transition.getAssigneeId()).isEqualTo("agent-2");
        assertThat(transition.getTrigger()).isEqualTo(StateTrigger.AGENT_TAKE_OVER);
        assertThat(transition.getReason()).isEqualTo("manual_assign");
        assertThat(transition.getTimestamp()).isNotNull();
        verify(metricsService).onTransition(saved, ConversationStatus.AGENT_HANDLED, "agent-1",
                StateTrigger.AGENT_TAKE_OVER, transition.getTimestamp());
    }

    @Test
    void recordsStatusChangeWithNullAssigneeWhenUnassigned() {
        recorder.record(conversation(ConversationStatus.PENDING_AGENT, ""),
                ConversationStatus.AGENT_HANDLED, "agent-1", StateTrigger.AGENT_RETURN_TO_QUEUE, null);

        ConversationStateTransition transition = captureSaved();
        assertThat(transition.getFromStatus()).isEqualTo(ConversationStatus.AGENT_HANDLED);
        assertThat(transition.getToStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(transition.getAssigneeId()).isNull();
    }

    @Test
    void recordsCreationFromNullStatus() {
        recorder.record(conversation(ConversationStatus.PENDING_AGENT, null),
                null, null, StateTrigger.CUSTOMER_NEW_MESSAGE, null);

        ConversationStateTransition transition = captureSaved();
        assertThat(transition.getFromStatus()).isNull();
        assertThat(transition.getToStatus()).isEqualTo(ConversationStatus.PENDING_AGENT);
        assertThat(transition.getTrigger()).isEqualTo(StateTrigger.CUSTOMER_NEW_MESSAGE);
    }

    @Test
    void trackCascadedOnlyUpdatesMetrics() {
        Conversation saved = conversation(ConversationStatus.RESOLVED, "agent-1");
        LocalDateTime at = LocalDateTime.of(2026, 10, 11, 8, 0);
        ConversationStateTransition transition = ConversationStateTransition.builder()
                .fromStatus(ConversationStatus.AGENT_HANDLED)
                .toStatus(ConversationStatus.RESOLVED)
                .trigger(StateTrigger.AGENT_RESOLVE)
                .timestamp(at)
                .build();

        recorder.trackCascaded(saved, transition, "agent-1");

        verify(transitionRepository, never()).save(any());
        verify(metricsService).onTransition(saved, ConversationStatus.AGENT_HANDLED, "agent-1",
                StateTrigger.AGENT_RESOLVE, at);
    }
}
