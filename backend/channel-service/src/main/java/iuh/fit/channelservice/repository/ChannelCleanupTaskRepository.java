package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelCleanupTask;
import iuh.fit.channelservice.model.ChannelType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Repository
public interface ChannelCleanupTaskRepository extends JpaRepository<ChannelCleanupTask, String> {

    List<ChannelCleanupTask> findByChannelTypeAndResolvedFalseAndAttemptsLessThan(ChannelType channelType,
            int maxAttempts);

    @Transactional
    long deleteByResolvedTrueAndResolvedAtBefore(Instant threshold);
}
