package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStateTransition;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationStateTransitionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Objects;

@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationTransitionRecorder {

    private final ConversationStateTransitionRepository transitionRepository;
    private final ConversationMetricsService metricsService;
    private final SlaClockService slaClockService;
    private final TicketAutomationService ticketAutomationService;

    public void record(Conversation saved, ConversationStatus fromStatus, String fromAssignee,
            StateTrigger trigger, String reason) {
        String toAssignee = normalize(saved.getAssignedAgentId());
        if (fromStatus == saved.getStatus() && Objects.equals(normalize(fromAssignee), toAssignee)) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        transitionRepository.save(ConversationStateTransition.builder()
                .conversation(saved)
                .fromStatus(fromStatus)
                .toStatus(saved.getStatus())
                .assigneeId(toAssignee)
                .trigger(trigger)
                .reason(reason)
                .timestamp(now)
                .build());
        metricsService.onTransition(saved, fromStatus, fromAssignee, trigger, now);
        updateSla(saved, fromStatus);
    }

    public void trackCascaded(Conversation saved, ConversationStateTransition transition, String fromAssignee) {
        metricsService.onTransition(saved, transition.getFromStatus(), fromAssignee, transition.getTrigger(),
                transition.getTimestamp());
        updateSla(saved, transition.getFromStatus());
    }

    /** Lỗi SLA/ticket không được làm hỏng việc đổi trạng thái hội thoại. */
    private void updateSla(Conversation saved, ConversationStatus fromStatus) {
        try {
            slaClockService.onTransition(saved, fromStatus);
        } catch (Exception e) {
            log.error("Failed to update SLA on transition conversationId={}", saved.getId(), e);
        }
        try {
            ticketAutomationService.onTransition(saved, fromStatus);
        } catch (Exception e) {
            log.error("Failed to update ticket on transition conversationId={}", saved.getId(), e);
        }
    }

    private static String normalize(String agentId) {
        return agentId == null || agentId.isBlank() ? null : agentId;
    }
}
