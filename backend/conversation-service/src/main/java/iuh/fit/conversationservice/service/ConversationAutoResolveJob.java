package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConversationAutoResolveJob {

    private final ConversationRepository conversationRepository;
    private final ConversationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;
    private final ConversationTransitionRecorder transitionRecorder;

    @Value("${app.conversation.auto-resolve.idle-days:3}")
    private int idleDays;

    // Quét mỗi tiếng một lần (Có thể thay đổi biểu thức cron tùy nhu cầu)
    @Scheduled(cron = "${app.conversation.auto-resolve.cron:0 0 * * * *}")
    @Transactional
    public void autoResolveIdleConversations() {
        LocalDateTime cutoff = LocalDateTime.now().minusDays(idleDays);
        List<Conversation> idleConvs = conversationRepository.findIdleConversations(cutoff);

        if (idleConvs.isEmpty()) {
            return;
        }

        log.info("Found {} idle conversations to auto-resolve (idle days threshold: {})", idleConvs.size(), idleDays);
        LocalDateTime now = LocalDateTime.now();

        for (Conversation conv : idleConvs) {
            ConversationStatus fromStatus = conv.getStatus();
            conv.setStatus(ConversationStatus.RESOLVED);
            conv.setHumanHandoffToken(null);
            conv.setClosedAt(now);
            conv.setUpdatedAt(now);
            conv.setUnreadCount(0);

            // Ghi nhận lịch sử chuyển đổi trạng thái
            ConversationStateTransition transition = ConversationStateTransition.builder()
                    .conversation(conv)
                    .fromStatus(fromStatus)
                    .toStatus(ConversationStatus.RESOLVED)
                    .assigneeId(conv.getAssignedAgentId())
                    .trigger(StateTrigger.SYSTEM_AUTO_RESOLVE)
                    .reason("Hệ thống tự động đóng cuộc hội thoại do không có hoạt động mới sau " + idleDays + " ngày")
                    .timestamp(now)
                    .build();
            conv.getStateTransitions().add(transition);

            Conversation saved = conversationRepository.save(conv);
            transitionRecorder.trackCascaded(saved, transition, saved.getAssignedAgentId());

            // Tạo sự kiện realtime để cập nhật UI của Agent
            try {
                Map<String, Object> eventPayload = new HashMap<>();
                eventPayload.put("eventName", "status.changed");
                eventPayload.put("conversationId", saved.getId());
                eventPayload.put("status", "RESOLVED");

                Map<String, Object> realtimeEvent = new HashMap<>();
                realtimeEvent.put("type", "conversation.updated");
                realtimeEvent.put("scope", "conversation");
                realtimeEvent.put("scopeId", saved.getId());
                realtimeEvent.put("workspaceId", saved.getTenantId());
                realtimeEvent.put("timestamp", Instant.now().toString());
                realtimeEvent.put("data", eventPayload);

                String payloadJson = objectMapper.writeValueAsString(realtimeEvent);

                outboxRepository.save(ConversationOutboxEvent.builder()
                        .tenantId(saved.getTenantId())
                        .aggregateType("conversation")
                        .aggregateId(saved.getId())
                        .workspaceId(saved.getTenantId())
                        .eventType("conversation.updated")
                        .exchange("redis")
                        .routingKey("conversation:realtime-topic")
                        .payload(payloadJson)
                        .createdAt(now)
                        .nextRetryAt(now)
                        .build());
            } catch (Exception e) {
                log.error("Failed to build auto-resolve outbox event for convId={}", saved.getId(), e);
            }
        }
        log.info("Auto-resolved {} conversations successfully.", idleConvs.size());
    }
}
