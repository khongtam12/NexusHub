package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.config.RabbitMQConfig;
import iuh.fit.knowledgeservice.event.ContentChangedEvent;
import iuh.fit.knowledgeservice.model.KnowledgeOutboxEvent;
import iuh.fit.knowledgeservice.model.OutboxStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Giai đoạn F3 (knowledge-w1-master-execution-plan-v1.0.md, N9) -- sao
 * nguyên khuôn
 * {@code conversation-service/service/ConversationOutboxPublisher.java},
 * khác đúng 1 chỗ: {@link RabbitTemplate} thay {@code StringRedisTemplate}.
 *
 * <p>Deserialize payload (JSON text) về lại đúng {@link ContentChangedEvent}
 * trước khi gửi -- xem javadoc {@code KnowledgeOutboxEvent.payload} để biết
 * vì sao không gửi thẳng chuỗi JSON qua {@link RabbitTemplate#convertAndSend}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeOutboxPublisher {

    private final KnowledgeOutboxEventRepository outboxRepository;
    private final RabbitTemplate rabbitTemplate;
    // Không @RequiredArgsConstructor-inject -- xem ghi chú ở
    // KnowledgeContentService.objectMapper: không có bean Spring-managed
    // kiểu com.fasterxml.jackson.databind.ObjectMapper ở phiên bản Spring
    // Boot này (auto-config chỉ tạo bean Jackson 3.x).
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Value("${app.outbox.max-attempts:5}")
    private int maxAttempts;

    @Scheduled(fixedDelayString = "${app.outbox.poll-ms:1000}")
    @Transactional
    public void publishPendingEvents() {
        LocalDateTime now = LocalDateTime.now();
        List<KnowledgeOutboxEvent> events =
                outboxRepository.findTop50ByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                        OutboxStatus.PENDING, now);

        for (KnowledgeOutboxEvent event : events) {
            try {
                ContentChangedEvent payload = objectMapper.readValue(event.getPayload(), ContentChangedEvent.class);
                rabbitTemplate.convertAndSend(RabbitMQConfig.CONTENT_CHANGED_QUEUE, payload);

                event.setStatus(OutboxStatus.PUBLISHED);
                event.setPublishedAt(LocalDateTime.now());
                event.setLastError(null);
                outboxRepository.save(event);

                log.info("Published outbox event id={}, aggregateId={}, eventType={}",
                        event.getId(), event.getAggregateId(), event.getEventType());
            } catch (Exception ex) {
                handleFailure(event, ex);
            }
        }
    }

    private void handleFailure(KnowledgeOutboxEvent event, Exception ex) {
        int nextAttempt = event.getAttempts() + 1;
        event.setAttempts(nextAttempt);
        event.setLastError(ex.getMessage());

        if (nextAttempt >= Math.min(event.getMaxAttempts(), maxAttempts)) {
            event.setStatus(OutboxStatus.FAILED);
            log.warn("Outbox event FAILED permanently id={}, aggregateId={}, error={}",
                    event.getId(), event.getAggregateId(), ex.getMessage());
        } else {
            event.setStatus(OutboxStatus.PENDING);
            event.setNextRetryAt(LocalDateTime.now().plusSeconds(backoffSeconds(nextAttempt)));
            log.warn("Outbox publish failed, will retry id={}, aggregateId={}, attempt={}, error={}",
                    event.getId(), event.getAggregateId(), nextAttempt, ex.getMessage());
        }

        outboxRepository.save(event);
    }

    private long backoffSeconds(int attempts) {
        long delay = 2L;
        for (int i = 1; i < attempts; i++) {
            delay = Math.min(delay * 2, 300L);
        }
        return delay;
    }
}
