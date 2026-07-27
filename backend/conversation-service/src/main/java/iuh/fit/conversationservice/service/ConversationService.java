package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.request.ConversationRequest;
import iuh.fit.conversationservice.dto.response.ConversationResponse;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class ConversationService {
    private final ConversationRepository conversationRepository;

    public ConversationService(ConversationRepository conversationRepository) {
        this.conversationRepository = conversationRepository;
    }

    @Transactional
    public ConversationResponse createConversation(ConversationRequest rq) {
        LocalDateTime now = LocalDateTime.now();

        boolean hasAgent = rq.getAssignedAgentId() != null && !rq.getAssignedAgentId().trim().isEmpty();
        ConversationStatus initialStatus = hasAgent ? ConversationStatus.AGENT_HANDLED : ConversationStatus.PENDING_AGENT;
        StateTrigger trigger = hasAgent ? StateTrigger.AGENT_TAKE_OVER : StateTrigger.CUSTOMER_NEW_MESSAGE;

        Conversation conversation = Conversation.builder()
                .contactId(rq.getContactId())
                .channelType(rq.getChannelType())
                .status(initialStatus)
                .assignedAgentId(hasAgent ? rq.getAssignedAgentId() : null)
                .createdAt(now)
                .updatedAt(now)
                .isSpam(false)
                .build();

        ConversationStateTransition transition = ConversationStateTransition.builder()
                .conversation(conversation)
                .fromStatus(null)
                .toStatus(initialStatus)
                .trigger(trigger)
                .reason("Khởi tạo cuộc hội thoại mới")
                .timestamp(now)
                .build();

        if (hasAgent) {
            ConversationAssignment assignment = ConversationAssignment.builder()
                    .stateTransition(transition)
                    .agentId(rq.getAssignedAgentId())
                    .status(AssignmentStatus.ACTIVE)
                    .assignedAt(now)
                    .reason("Gán Agent trực tiếp khi khởi tạo")
                    .build();

            transition.getAssignments().add(assignment);
        }

        conversation.getStateTransitions().add(transition);

        Conversation saved = conversationRepository.save(conversation);

        return ConversationResponse.builder()
                .id(saved.getId())
                .contactId(saved.getContactId())
                .channelType(saved.getChannelType())
                .status(saved.getStatus())
                .assignedAgentId(saved.getAssignedAgentId())
                .createdAt(saved.getCreatedAt())
                .updatedAt(saved.getUpdatedAt())
                .closedAt(saved.getClosedAt())
                .isSpam(saved.getIsSpam())
                .lastReadMessageId(saved.getLastReadMessageId())
                .lastHandoffAt(saved.getLastHandoffAt())
                .build();
    }
    
}
