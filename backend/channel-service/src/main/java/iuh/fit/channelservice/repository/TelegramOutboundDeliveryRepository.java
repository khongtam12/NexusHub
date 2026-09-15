package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.TelegramDeliveryStatus;
import iuh.fit.channelservice.model.TelegramOutboundDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Repository
public interface TelegramOutboundDeliveryRepository extends JpaRepository<TelegramOutboundDelivery, String> {

    List<TelegramOutboundDelivery> findByStatusIn(List<TelegramDeliveryStatus> statuses);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO telegram_outbound_deliveries
                (message_id, conversation_id, status, attempts, created_at, claimed_at, sent_parts)
            VALUES (:messageId, :conversationId, 'PENDING', 1, now(), now(), 0)
            ON CONFLICT (message_id) DO UPDATE
            SET status = 'PENDING',
                attempts = telegram_outbound_deliveries.attempts + 1,
                claimed_at = now()
            WHERE telegram_outbound_deliveries.status = 'FAILED'
               OR (telegram_outbound_deliveries.status = 'PENDING'
                   AND COALESCE(telegram_outbound_deliveries.claimed_at, telegram_outbound_deliveries.created_at)
                       < now() - make_interval(mins => :stalePendingMinutes))
            """, nativeQuery = true)
    int tryClaim(@Param("messageId") String messageId,
            @Param("conversationId") String conversationId,
            @Param("stalePendingMinutes") int stalePendingMinutes);

    @Modifying
    @Transactional
    @Query(value = "UPDATE telegram_outbound_deliveries SET sent_parts = :sentParts WHERE message_id = :messageId",
            nativeQuery = true)
    int updateSentParts(@Param("messageId") String messageId, @Param("sentParts") int sentParts);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM telegram_outbound_deliveries WHERE status IN (:statuses) AND created_at < :threshold",
            nativeQuery = true)
    int deleteByStatusCreatedBefore(@Param("statuses") List<String> statuses,
            @Param("threshold") Instant threshold);
}
