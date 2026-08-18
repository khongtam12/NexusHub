package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationMention;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationMentionRepository extends JpaRepository<ConversationMention, String> {
    Page<ConversationMention> findByTenantIdAndMentionedAgentIdOrderByCreatedAtDesc(
            String tenantId,
            String mentionedAgentId,
            Pageable pageable
    );

    int countByTenantIdAndMentionedAgentIdAndIsReadFalse(String tenantId, String mentionedAgentId);

    boolean existsByMessageIdAndMentionedAgentId(String messageId, String mentionedAgentId);
}
