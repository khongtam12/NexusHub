package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelInboundOutbox;
import iuh.fit.channelservice.model.ChannelInboundOutboxStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.util.Collection;
import java.util.List;

public interface ChannelInboundOutboxRepository extends JpaRepository<ChannelInboundOutbox, String> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select e from ChannelInboundOutbox e where e.status in :statuses and (e.nextRetryAt is null or e.nextRetryAt <= :now) order by e.createdAt")
    List<ChannelInboundOutbox> lockReady(Collection<ChannelInboundOutboxStatus> statuses, Instant now,
            Pageable pageable);

    @Modifying
    @Query("delete from ChannelInboundOutbox e where e.status = :status and e.publishedAt < :threshold")
    int deletePublishedBefore(ChannelInboundOutboxStatus status, Instant threshold);

    List<ChannelInboundOutbox> findByStatusOrderByCreatedAtAsc(ChannelInboundOutboxStatus status, Pageable pageable);
}
