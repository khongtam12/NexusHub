package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.dto.projection.AgentWorkloadProjection;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, String>,
                org.springframework.data.jpa.repository.JpaSpecificationExecutor<Conversation> {
        Optional<Conversation> findByIdAndTenantId(String id, String tenantId);

        @Lock(LockModeType.PESSIMISTIC_WRITE)
        @Query("SELECT c FROM Conversation c WHERE c.id = :id AND c.tenantId = :tenantId")
        Optional<Conversation> findByIdAndTenantIdForUpdate(@Param("id") String id, @Param("tenantId") String tenantId);

        @Query("SELECT c FROM Conversation c WHERE c.assignedAgentId = :assignedAgentId AND c.status = 'AGENT_HANDLED' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        List<Conversation> findByAssignedAgentId(@Param("assignedAgentId") String assignedAgentId);

        @Query("SELECT c FROM Conversation c WHERE c.assignedAgentId = :assignedAgentId AND c.status = 'AGENT_HANDLED' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findByAssignedAgentIdOrderByLastMessageSentAtDesc(
                        @Param("assignedAgentId") String assignedAgentId, Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.contactId = :contactId AND c.status != 'RESOLVED' ORDER BY c.createdAt DESC")
        List<Conversation> findActiveConversationsByContactId(@Param("contactId") String contactId);

        long countByAssignedAgentIdAndStatusNot(String assignedAgentId,
                        iuh.fit.conversationservice.model.ConversationStatus status);

        @Modifying
        @Query("UPDATE Conversation c SET c.lastAwayMessageAt = :now WHERE c.id = :id "
                        + "AND (c.lastAwayMessageAt IS NULL OR c.lastAwayMessageAt < :resendAfter)")
        int claimAwayMessage(@Param("id") String id, @Param("now") LocalDateTime now,
                        @Param("resendAfter") LocalDateTime resendAfter);

        @Modifying
        @Query("UPDATE Conversation c SET c.contactId = :newContactId WHERE c.contactId = :oldContactId")
        int reassignContactId(@Param("oldContactId") String oldContactId, @Param("newContactId") String newContactId);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.assignedAgentId = :memberId AND c.status = 'AGENT_HANDLED'")
        int countAssignedToMe(@Param("memberId") String memberId);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.inbox.tenantId = :tenantId AND c.assignedAgentId IS NULL AND c.status = 'PENDING_AGENT'")
        int countUnassignedByTenantId(@Param("tenantId") String tenantId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.assignedAgentId IS NULL AND c.status = 'PENDING_AGENT' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        List<Conversation> findUnassignedConversationsByTenantId(@Param("tenantId") String tenantId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.assignedAgentId IS NULL AND c.status = 'PENDING_AGENT' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findUnassignedConversationsByTenantId(@Param("tenantId") String tenantId, Pageable pageable);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.status != 'RESOLVED' and c.tenantId = :tenantId")
        int countAllActive(@Param("tenantId") String tenantId);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.tenantId = :tenantId AND c.status = 'BOT_HANDLED' AND (c.isSpam IS NULL OR c.isSpam = false)")
        int countNeedsTeammateInput(@Param("tenantId") String tenantId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.status = 'BOT_HANDLED' AND (c.isSpam IS NULL OR c.isSpam = false) ORDER BY COALESCE(c.lastMessageSentAt, c.createdAt) DESC")
        Page<Conversation> findNeedsTeammateInput(@Param("tenantId") String tenantId, Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.status <> 'RESOLVED' AND c.lastHandoffAt IS NOT NULL AND (c.isSpam IS NULL OR c.isSpam = false) ORDER BY c.lastHandoffAt DESC")
        Page<Conversation> findEscalated(@Param("tenantId") String tenantId, Pageable pageable);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.tenantId = :tenantId AND c.status <> 'RESOLVED' AND c.lastHandoffAt IS NOT NULL AND (c.isSpam IS NULL OR c.isSpam = false)")
        int countEscalated(@Param("tenantId") String tenantId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.assignedAgentId = :agentId AND c.status = 'AGENT_HANDLED' AND c.channelType IN :channelTypes ORDER BY c.lastMessageSentAt DESC")
        Page<Conversation> findAssignedByChannelTypes(@Param("tenantId") String tenantId,
                        @Param("agentId") String agentId,
                        @Param("channelTypes") List<String> channelTypes,
                        Pageable pageable);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.tenantId = :tenantId AND c.assignedAgentId = :agentId AND c.status = 'AGENT_HANDLED' AND c.channelType IN :channelTypes")
        int countAssignedByChannelTypes(@Param("tenantId") String tenantId,
                        @Param("agentId") String agentId,
                        @Param("channelTypes") List<String> channelTypes);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.inbox.id = :inboxId " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        List<Conversation> findByTenantIdAndInboxId(@Param("tenantId") String tenantId,
                        @Param("inboxId") String inboxId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.inbox.id = :inboxId " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findByTenantIdAndInboxIdPaged(@Param("tenantId") String tenantId,
                        @Param("inboxId") String inboxId, Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.inbox.id = :inboxId " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        List<Conversation> findByInboxId(@Param("inboxId") String inboxId);

        @Query("SELECT c FROM Conversation c WHERE c.inbox.id = :inboxId " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findByInboxIdPaged(@Param("inboxId") String inboxId, Pageable pageable);

        @Query("SELECT COUNT(c) FROM Conversation c WHERE c.inbox.id = :inboxId AND c.status <> iuh.fit.conversationservice.model.ConversationStatus.RESOLVED")
        long countOpenConversationsByInboxId(@Param("inboxId") String inboxId);

        @Query("SELECT c FROM Conversation c WHERE c.inbox.id = :inboxId AND c.status <> iuh.fit.conversationservice.model.ConversationStatus.RESOLVED")
        List<Conversation> findOpenConversationsByInboxId(@Param("inboxId") String inboxId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId and c.status='RESOLVED' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findByTenantIdAndStatus_Resolved(@Param("tenantId") String tenantId, Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId and c.isSpam = true " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findByTenantIdAndisSpam(@Param("tenantId") String tenantId, Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId and c.status != 'RESOLVED' " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> getAllConversationActive(@Param("tenantId") String tenantId, Pageable pageable);

        @Query(value = "SELECT c FROM Conversation c LEFT JOIN FETCH c.inbox WHERE c.tenantId = :tenantId AND c.contactId = :contactId AND c.id <> :excludedId AND (c.isSpam IS NULL OR c.isSpam = false) ORDER BY COALESCE(c.lastMessageSentAt, c.createdAt) DESC",
                        countQuery = "SELECT COUNT(c) FROM Conversation c WHERE c.tenantId = :tenantId AND c.contactId = :contactId AND c.id <> :excludedId AND (c.isSpam IS NULL OR c.isSpam = false)")
        Page<Conversation> findRecentByContact(@Param("tenantId") String tenantId,
                        @Param("contactId") String contactId,
                        @Param("excludedId") String excludedId,
                        Pageable pageable);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.assignedAgentId IS NULL AND c.status = 'PENDING_AGENT' " +
                        "AND (c.inbox.id IN (SELECT tm.inbox.id FROM TeamInboxMember tm WHERE tm.memberId = :memberId)) " +
                        "ORDER BY CASE WHEN c.lastMessageSentAt IS NULL OR c.lastMessageSentAt < c.createdAt " +
                        "THEN c.createdAt ELSE c.lastMessageSentAt END DESC, c.id DESC")
        Page<Conversation> findUnassignedConversationsByTenantIdAndMemberId(
                        @Param("tenantId") String tenantId,
                        @Param("memberId") String memberId,
                        Pageable pageable);

        @Query("SELECT c.assignedAgentId AS agentId, COUNT(c) AS activeCount " +
                        "FROM Conversation c " +
                        "WHERE c.assignedAgentId IN :agentIds AND c.status <> iuh.fit.conversationservice.model.ConversationStatus.RESOLVED "
                        +
                        "GROUP BY c.assignedAgentId")
        List<AgentWorkloadProjection> countActiveByAgentIds(@Param("agentIds") List<String> agentIds);

        long countByAssignedAgentIdAndInboxIdAndStatusNot(
                        String assignedAgentId,
                        String inboxId,
                        ConversationStatus status);

        @Query("SELECT c.assignedAgentId AS agentId, COUNT(c) AS activeCount " +
                        "FROM Conversation c " +
                        "WHERE c.assignedAgentId IN :agentIds AND c.inbox.id = :inboxId AND c.status <> 'RESOLVED' " +
                        "GROUP BY c.assignedAgentId")
        List<AgentWorkloadProjection> countActiveConversationsByAgentIdsAndInbox(
                        @Param("agentIds") List<String> agentIds,
                        @Param("inboxId") String inboxId);

        @Query("SELECT c FROM Conversation c LEFT JOIN FETCH c.inbox WHERE c.id = :id")
        Optional<Conversation> findByIdWithInbox(@Param("id") String id);

        Optional<Conversation> findFirstByContactIdOrderByCreatedAtDesc(String contactId);

        @Query("SELECT c FROM Conversation c WHERE c.status != 'RESOLVED' AND " +
                        "(c.lastMessageSentAt < :cutoff OR (c.lastMessageSentAt IS NULL AND c.updatedAt < :cutoff))")
        List<Conversation> findIdleConversations(@Param("cutoff") LocalDateTime cutoff);

    /**
     * Cuộc hội thoại gần nhất của contact TRÊN ĐÚNG KÊNH đó. Một contact có thể
     * nhắn từ nhiều kênh (nhiều bot Telegram của cùng tenant, hoặc widget và
     * Telegram sau khi hai contact được merge), nên tra theo mỗi contactId sẽ trả
     * nhầm cuộc hội thoại của kênh khác và agent trả lời sẽ đi sai đường.
     */
    Optional<Conversation> findFirstByContactIdAndChannelIdOrderByCreatedAtDesc(String contactId, String channelId);

    /**
     * Dành cho dữ liệu tạo trước khi có cột channel_id: khớp tạm theo loại kênh để
     * không cắt đứt luồng hội thoại đang chạy, sau đó channel_id sẽ được điền vào.
     */
    Optional<Conversation> findFirstByContactIdAndChannelIdIsNullAndChannelTypeOrderByCreatedAtDesc(
            String contactId, String channelType);

        Optional<Conversation> findByEmailThreadId(String emailThreadId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.channelType = 'EMAIL' AND c.channelId = :channelId AND c.emailThreadId = :emailThreadId ORDER BY c.createdAt DESC")
        List<Conversation> findEmailConversationsByThreadIdAndChannelId(
                        @Param("tenantId") String tenantId,
                        @Param("emailThreadId") String emailThreadId,
                        @Param("channelId") String channelId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.channelType = 'EMAIL' AND c.mailboxConnectionId = :mailboxConnectionId AND c.emailThreadId = :emailThreadId ORDER BY c.createdAt DESC")
        List<Conversation> findEmailConversationsByThreadIdAndMailboxConnectionId(
                        @Param("tenantId") String tenantId,
                        @Param("emailThreadId") String emailThreadId,
                        @Param("mailboxConnectionId") String mailboxConnectionId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.contactId = :contactId AND c.channelType = :channelType AND c.channelId = :channelId AND c.status != 'RESOLVED' ORDER BY c.createdAt DESC")
        List<Conversation> findActiveConversationsByContactIdAndChannelTypeAndChannelId(
                        @Param("tenantId") String tenantId,
                        @Param("contactId") String contactId,
                        @Param("channelType") String channelType,
                        @Param("channelId") String channelId);

        @Query("SELECT c FROM Conversation c WHERE c.tenantId = :tenantId AND c.contactId = :contactId AND c.channelType = :channelType AND c.mailboxConnectionId = :mailboxConnectionId AND c.status != 'RESOLVED' ORDER BY c.createdAt DESC")
        List<Conversation> findActiveConversationsByContactIdAndChannelTypeAndMailboxConnectionId(
                        @Param("tenantId") String tenantId,
                        @Param("contactId") String contactId,
                        @Param("channelType") String channelType,
                        @Param("mailboxConnectionId") String mailboxConnectionId);

        @Query("SELECT DISTINCT c.contactId FROM Conversation c WHERE c.tenantId = :tenantId AND c.channelId = :channelId AND c.contactId IN :contactIds")
        List<String> findContactIdsWithConversationOnChannel(@Param("tenantId") String tenantId,
                        @Param("channelId") String channelId,
                        @Param("contactIds") Collection<String> contactIds);

        @Query("SELECT c FROM Conversation c WHERE c.contactId = :contactId AND c.channelType = :channelType AND c.status != 'RESOLVED' ORDER BY c.createdAt DESC")
        List<Conversation> findActiveConversationsByContactIdAndChannelType(
                        @Param("contactId") String contactId,
                        @Param("channelType") String channelType);

}
