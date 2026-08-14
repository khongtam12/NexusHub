package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.model.ConversationOutboxStatus;
import iuh.fit.conversationservice.repository.ConversationOutboxRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
@Slf4j
public class ConversationOutboxCleanupJob {

    private final ConversationOutboxRepository outboxRepository;

    @Value("${app.outbox.retention.published-days:7}")
    private int publishedRetentionDays;

    @Value("${app.outbox.retention.failed-days:30}")
    private int failedRetentionDays;

    @Scheduled(cron = "${app.outbox.cleanup-cron:0 0 3 * * *}")
    @Transactional
    public void cleanupOldOutboxEvents() {
        LocalDateTime now = LocalDateTime.now();

        LocalDateTime publishedCutoff = now.minusDays(publishedRetentionDays);
        int publishedDeleted = outboxRepository.deletePublishedBefore(
                ConversationOutboxStatus.PUBLISHED,
                publishedCutoff
        );

        LocalDateTime failedCutoff = now.minusDays(failedRetentionDays);
        int failedDeleted = outboxRepository.deleteFailedBefore(
                ConversationOutboxStatus.FAILED,
                failedCutoff
        );

        if (publishedDeleted > 0 || failedDeleted > 0) {
            log.info("Outbox cleanup done. publishedDeleted={}, failedDeleted={}",
                    publishedDeleted, failedDeleted);
        }
    }
}