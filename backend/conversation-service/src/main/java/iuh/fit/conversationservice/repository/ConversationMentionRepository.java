package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationMention;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

public interface ConversationMentionRepository extends JpaRepository<ConversationMention, String>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<ConversationMention> {
        Page<ConversationMention> findByTenantIdAndMentionedAgentIdOrderByCreatedAtDesc(
                        String tenantId,
                        String mentionedAgentId,
                        Pageable pageable);

        int countByTenantIdAndMentionedAgentIdAndIsReadFalse(String tenantId, String mentionedAgentId);

        boolean existsByMessageIdAndMentionedAgentId(String messageId, String mentionedAgentId);

        @Modifying
        @Transactional
        @Query("UPDATE ConversationMention m SET m.isRead = true, m.readAt = :readAt " +
                        "WHERE m.conversation.id = :conversationId AND m.mentionedAgentId = :mentionedAgentId AND m.isRead = false")
        int markConversationMentionsAsRead(
                        @Param("conversationId") String conversationId,
                        @Param("mentionedAgentId") String mentionedAgentId,
                        @Param("readAt") LocalDateTime readAt);

        int countByConversationIdAndMentionedAgentIdAndIsReadFalse(String conversationId, String mentionedAgentId);

}
