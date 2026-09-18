package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelInboundEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface ChannelInboundEventRepository extends JpaRepository<ChannelInboundEvent, String> {

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO channel_inbound_events (id, channel_id, external_event_id, processed_at)
            VALUES (:id, :channelId, :externalEventId, now())
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int tryClaim(@Param("id") String id,
            @Param("channelId") String channelId,
            @Param("externalEventId") String externalEventId);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM channel_inbound_events WHERE id = :id", nativeQuery = true)
    int release(@Param("id") String id);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM channel_inbound_events WHERE processed_at < :threshold",
            nativeQuery = true)
    int deleteProcessedBefore(@Param("threshold") java.time.Instant threshold);
}
