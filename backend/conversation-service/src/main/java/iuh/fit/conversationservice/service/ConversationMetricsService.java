package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationMetrics;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.repository.ConversationMetricsRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class ConversationMetricsService {

    private static final String AUTOMATED_SENDER_PREFIX = "system:";

    private final ConversationMetricsRepository metricsRepository;

    @Transactional
    public void onTransition(Conversation saved, ConversationStatus fromStatus, String fromAssignee,
            StateTrigger trigger, LocalDateTime at) {
        ConversationStatus toStatus = saved.getStatus();
        String previousAssignee = normalize(fromAssignee);
        String currentAssignee = normalize(saved.getAssignedAgentId());

        if (fromStatus == null) {
            createIfAbsent(saved, toStatus, currentAssignee, trigger, at);
            return;
        }

        String id = saved.getId();
        if (!metricsRepository.existsById(id)) {
            return;
        }

        if (needsHuman(toStatus)) {
            metricsRepository.markFirstHandoff(id, at, trigger);
        }
        if (currentAssignee != null) {
            metricsRepository.markFirstAssigned(id, at);
        }
        if (toStatus == ConversationStatus.RESOLVED && fromStatus != ConversationStatus.RESOLVED) {
            metricsRepository.markFirstResolved(id, at);
        }
        if (fromStatus == ConversationStatus.RESOLVED && toStatus != ConversationStatus.RESOLVED) {
            metricsRepository.incrementReopen(id);
        }
        if (previousAssignee != null && currentAssignee != null
                && !Objects.equals(previousAssignee, currentAssignee)) {
            metricsRepository.incrementTransfer(id);
        }
    }

    @Transactional
    public void onMessage(String conversationId, String senderType, String senderId, LocalDateTime sentAt) {
        if (conversationId == null || senderType == null || !metricsRepository.existsById(conversationId)) {
            return;
        }

        String sender = senderType.toUpperCase();
        if ("AGENT".equals(sender) && isAutomatedSender(senderId)) {
            sender = "BOT";
        }

        switch (sender) {
            case "CUSTOMER" -> metricsRepository.incrementInboundMessages(conversationId);
            case "BOT" -> metricsRepository.incrementBotMessages(conversationId);
            case "AGENT" -> {
                metricsRepository.incrementAgentMessages(conversationId);
                metricsRepository.markFirstHandoff(conversationId, sentAt, StateTrigger.AGENT_TAKE_OVER);
                metricsRepository.markFirstAgentReply(conversationId, sentAt, normalize(senderId));
            }
            default -> {
            }
        }
    }

    private void createIfAbsent(Conversation saved, ConversationStatus toStatus, String assignee,
            StateTrigger trigger, LocalDateTime at) {
        if (metricsRepository.existsById(saved.getId())) {
            return;
        }

        LocalDateTime createdAt = saved.getCreatedAt() != null ? saved.getCreatedAt() : at;
        boolean needsHuman = needsHuman(toStatus);
        metricsRepository.save(ConversationMetrics.builder()
                .conversation(saved)
                .tenantId(saved.getTenantId())
                .createdAt(createdAt)
                .firstHandoffAt(needsHuman ? createdAt : null)
                .firstHandoffTrigger(needsHuman ? trigger : null)
                .firstAssignedAt(assignee != null ? createdAt : null)
                .build());
    }

    private static boolean isAutomatedSender(String senderId) {
        return senderId != null && senderId.startsWith(AUTOMATED_SENDER_PREFIX);
    }

    private static boolean needsHuman(ConversationStatus status) {
        return status == ConversationStatus.PENDING_AGENT || status == ConversationStatus.AGENT_HANDLED;
    }

    private static String normalize(String agentId) {
        return agentId == null || agentId.isBlank() ? null : agentId;
    }
}
