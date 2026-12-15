package iuh.fit.channelservice.repository;

import iuh.fit.channelservice.model.ChannelDeliveryStatus;
import iuh.fit.channelservice.model.ChannelOutboundDelivery;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Repository
public interface ChannelOutboundDeliveryRepository extends JpaRepository<ChannelOutboundDelivery, String> {

    List<ChannelOutboundDelivery> findByStatusIn(List<ChannelDeliveryStatus> statuses);

    @Modifying
    @Transactional
    @Query(value = """
            INSERT INTO channel_outbound_deliveries
                (message_id, conversation_id, status, attempts, created_at, claimed_at, sent_parts,
                 sent_text_parts, sent_attachment_parts)
            VALUES (:messageId, :conversationId, 'PENDING', 1, now(), now(), 0, 0, 0)
            ON CONFLICT (message_id) DO UPDATE
            SET status = 'PENDING',
                attempts = channel_outbound_deliveries.attempts + 1,
                claimed_at = now()
            WHERE channel_outbound_deliveries.status = 'FAILED'
               OR (channel_outbound_deliveries.status = 'PENDING'
                   AND COALESCE(channel_outbound_deliveries.claimed_at, channel_outbound_deliveries.created_at)
                       < now() - make_interval(mins => :stalePendingMinutes))
            """, nativeQuery = true)
    int tryClaim(@Param("messageId") String messageId,
            @Param("conversationId") String conversationId,
            @Param("stalePendingMinutes") int stalePendingMinutes);

    @Modifying
    @Transactional
    @Query(value = "UPDATE channel_outbound_deliveries SET sent_parts = :sentParts WHERE message_id = :messageId",
            nativeQuery = true)
    int updateSentParts(@Param("messageId") String messageId, @Param("sentParts") int sentParts);

    @Modifying
    @Transactional
    @Query("""
            UPDATE ChannelOutboundDelivery d SET d.sentTextParts =
                CASE WHEN d.sentTextParts < :parts THEN :parts ELSE d.sentTextParts END
            WHERE d.messageId = :messageId AND d.sentTextParts IS NOT NULL
            """)
    int updateSentTextParts(@Param("messageId") String messageId, @Param("parts") int parts);

    @Modifying
    @Transactional
    @Query("""
            UPDATE ChannelOutboundDelivery d SET d.sentAttachmentParts =
                CASE WHEN d.sentAttachmentParts < :parts THEN :parts ELSE d.sentAttachmentParts END
            WHERE d.messageId = :messageId AND d.sentAttachmentParts IS NOT NULL
            """)
    int updateSentAttachmentParts(@Param("messageId") String messageId, @Param("parts") int parts);

    @Modifying
    @Transactional
    @Query(value = "DELETE FROM channel_outbound_deliveries WHERE status IN (:statuses) AND created_at < :threshold",
            nativeQuery = true)
    int deleteByStatusCreatedBefore(@Param("statuses") List<String> statuses,
            @Param("threshold") Instant threshold);
}
