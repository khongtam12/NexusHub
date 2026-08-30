package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.OutboxStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

// Giai đoạn F4 -- sao nguyên khuôn
// conversation-service/service/ConversationOutboxCleanupJob.java.
@Service
@RequiredArgsConstructor
@Slf4j
public class KnowledgeOutboxCleanupJob {

    private final KnowledgeOutboxEventRepository outboxRepository;

    @Value("${app.outbox.retention.published-days:7}")
    private int publishedRetentionDays;

    @Value("${app.outbox.retention.failed-days:30}")
    private int failedRetentionDays;

    @Scheduled(cron = "${app.outbox.cleanup-cron:0 0 3 * * *}")
    @Transactional
    public void cleanupOldOutboxEvents() {
        LocalDateTime now = LocalDateTime.now();

        LocalDateTime publishedCutoff = now.minusDays(publishedRetentionDays);
        int publishedDeleted = outboxRepository.deletePublishedBefore(OutboxStatus.PUBLISHED, publishedCutoff);

        LocalDateTime failedCutoff = now.minusDays(failedRetentionDays);
        int failedDeleted = outboxRepository.deleteFailedBefore(OutboxStatus.FAILED, failedCutoff);

        if (publishedDeleted > 0 || failedDeleted > 0) {
            log.info("Outbox cleanup done. publishedDeleted={}, failedDeleted={}", publishedDeleted, failedDeleted);
        }
    }
}
