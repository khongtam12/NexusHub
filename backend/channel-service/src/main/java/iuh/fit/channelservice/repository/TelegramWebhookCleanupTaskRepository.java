package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TelegramWebhookCleanupTask;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Repository
public interface TelegramWebhookCleanupTaskRepository extends JpaRepository<TelegramWebhookCleanupTask, String> {

    List<TelegramWebhookCleanupTask> findByResolvedFalseAndAttemptsLessThan(int maxAttempts);

    @Transactional
    long deleteByResolvedTrueAndResolvedAtBefore(Instant threshold);
}
