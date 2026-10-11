package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStateTransition;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationStateTransitionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class ConversationTransitionRecorder {

    private final ConversationStateTransitionRepository transitionRepository;

    public void record(Conversation saved, ConversationStatus fromStatus, String fromAssignee,
            StateTrigger trigger, String reason) {
        String toAssignee = normalize(saved.getAssignedAgentId());
        if (fromStatus == saved.getStatus() && Objects.equals(normalize(fromAssignee), toAssignee)) {
            return;
        }

        transitionRepository.save(ConversationStateTransition.builder()
                .conversation(saved)
                .fromStatus(fromStatus)
                .toStatus(saved.getStatus())
                .assigneeId(toAssignee)
                .trigger(trigger)
                .reason(reason)
                .timestamp(LocalDateTime.now())
                .build());
    }

    private static String normalize(String agentId) {
        return agentId == null || agentId.isBlank() ? null : agentId;
    }
}
