package iuh.fit.conversationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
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
 * Phát sự kiện realtime "conversation.updated" (eventName = sla.updated) qua outbox khi SLA
 * của hội thoại thay đổi, theo cùng cách ConversationAutoResolveJob đang làm.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlaRealtimePublisher {

    static final String EVENT_NAME = "sla.updated";

    private final ConversationOutboxRepository outboxRepository;
    private final ObjectMapper objectMapper;

    public void publish(String tenantId, String conversationId, ConversationSlaResponse sla) {
        try {
            Map<String, Object> data = new HashMap<>();
            data.put("eventName", EVENT_NAME);
            data.put("conversationId", conversationId);
            data.put("sla", sla);

            Map<String, Object> event = new HashMap<>();
            event.put("type", "conversation.updated");
            event.put("scope", "conversation");
            event.put("scopeId", conversationId);
            event.put("workspaceId", tenantId);
            event.put("timestamp", Instant.now().toString());
            event.put("data", data);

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
            log.error("Failed to enqueue SLA realtime event conversationId={}", conversationId, e);
        }
    }
}
