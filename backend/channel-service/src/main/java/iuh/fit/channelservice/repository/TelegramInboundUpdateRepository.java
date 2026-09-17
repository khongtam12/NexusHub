package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TelegramInboundUpdate;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface TelegramInboundUpdateRepository extends JpaRepository<TelegramInboundUpdate, String> {

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO telegram_inbound_updates (id, channel_id, update_id, processed_at)
            VALUES (:id, :channelId, :updateId, now())
            ON CONFLICT (id) DO NOTHING
            """, nativeQuery = true)
    int tryClaim(@Param("id") String id,
            @Param("channelId") String channelId,
            @Param("updateId") Long updateId);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM telegram_inbound_updates WHERE id = :id", nativeQuery = true)
    int release(@Param("id") String id);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM telegram_inbound_updates WHERE processed_at < :threshold",
            nativeQuery = true)
    int deleteProcessedBefore(@Param("threshold") java.time.Instant threshold);
}
