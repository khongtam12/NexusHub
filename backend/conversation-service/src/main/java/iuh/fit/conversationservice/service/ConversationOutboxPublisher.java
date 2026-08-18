package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.ConversationOutboxEvent;
import iuh.fit.conversationservice.model.ConversationOutboxStatus;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConversationOutboxPublisher {

    private final ConversationOutboxRepository outboxRepository;
    private final StringRedisTemplate redisTemplate;

    @Value("${app.outbox.max-attempts:5}")
    private int maxAttempts;

    @Scheduled(fixedDelayString = "${app.outbox.poll-ms:1000}")
    @Transactional
    public void publishPendingEvents() {
        LocalDateTime now = LocalDateTime.now();
        List<ConversationOutboxEvent> events =
                outboxRepository.findTop50ByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
                        ConversationOutboxStatus.PENDING,
                        now
                );

        for (ConversationOutboxEvent event : events) {
            try {
                redisTemplate.convertAndSend(event.getRoutingKey(), event.getPayload());

                event.setStatus(ConversationOutboxStatus.PUBLISHED);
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

    private void handleFailure(ConversationOutboxEvent event, Exception ex) {
        int nextAttempt = event.getAttempts() + 1;
        event.setAttempts(nextAttempt);
        event.setLastError(ex.getMessage());

        if (nextAttempt >= Math.min(event.getMaxAttempts(), maxAttempts)) {
            event.setStatus(ConversationOutboxStatus.FAILED);
            log.warn("Outbox event FAILED permanently id={}, aggregateId={}, error={}",
                    event.getId(), event.getAggregateId(), ex.getMessage());
        } else {
            event.setStatus(ConversationOutboxStatus.PENDING);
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