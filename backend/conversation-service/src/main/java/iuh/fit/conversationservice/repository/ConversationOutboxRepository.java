package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationOutboxEvent;
import iuh.fit.conversationservice.model.ConversationOutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface ConversationOutboxRepository extends JpaRepository<ConversationOutboxEvent, String> {

    List<ConversationOutboxEvent> findTop50ByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
            ConversationOutboxStatus status,
            LocalDateTime nextRetryAt
    );

    @Modifying
    @Query("delete from ConversationOutboxEvent e where e.status = :status and e.publishedAt < :cutoff")
    int deletePublishedBefore(ConversationOutboxStatus status, LocalDateTime cutoff);

    @Modifying
    @Query("delete from ConversationOutboxEvent e where e.status = :status and e.createdAt < :cutoff")
    int deleteFailedBefore(ConversationOutboxStatus status, LocalDateTime cutoff);
}