package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeOutboxEvent;
import iuh.fit.knowledgeservice.model.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

// Giai đoạn F1 -- sao nguyên khuôn
// conversation-service/repository/ConversationOutboxRepository.java.
@Repository
public interface KnowledgeOutboxEventRepository extends JpaRepository<KnowledgeOutboxEvent, String> {

    List<KnowledgeOutboxEvent> findTop50ByStatusAndNextRetryAtLessThanEqualOrderByCreatedAtAsc(
            OutboxStatus status, LocalDateTime nextRetryAt);

    @Modifying
    @Query("delete from KnowledgeOutboxEvent e where e.status = :status and e.publishedAt < :cutoff")
    int deletePublishedBefore(OutboxStatus status, LocalDateTime cutoff);

    @Modifying
    @Query("delete from KnowledgeOutboxEvent e where e.status = :status and e.createdAt < :cutoff")
    int deleteFailedBefore(OutboxStatus status, LocalDateTime cutoff);
}
