package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.model.ConversationOutboxEvent;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * Ghi sự kiện realtime "conversation.updated" vào outbox (frontend nhận qua message-service),
 * theo cùng cách ConversationAutoResolveJob và SlaRealtimePublisher đang làm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ConversationRealtimeOutbox {

    private final ConversationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    /** {@code data} được gửi nguyên trong trường data của sự kiện, kèm eventName và conversationId. */
    public void publishConversationUpdated(String tenantId, String conversationId, String eventName, Map<String, Object> data) {
        try {
            Map<String, Object> payload = new HashMap<>(data);
            payload.put("eventName", eventName);
            payload.put("conversationId", conversationId);

            Map<String, Object> event = new HashMap<>();
            event.put("type", "conversation.updated");
            event.put("scope", "conversation");
            event.put("scopeId", conversationId);
            event.put("workspaceId", tenantId);
            event.put("timestamp", Instant.now().toString());
            event.put("data", payload);

            LocalDateTime now = LocalDateTime.now();
            outboxRepository.save(ConversationOutboxEvent.builder()
                    .tenantId(tenantId)
                    .aggregateType("conversation")
                    .aggregateId(conversationId)
                    .workspaceId(tenantId)
                    .eventType("conversation.updated")
                    .exchange("redis")
                    .routingKey("conversation:realtime-topic")
                    .payload(objectMapper.writeValueAsString(event))
                    .createdAt(now)
                    .nextRetryAt(now)
                    .build());
        } catch (Exception e) {
            log.error("Failed to enqueue realtime event {} conversationId={}", eventName, conversationId, e);
        }
    }
}
