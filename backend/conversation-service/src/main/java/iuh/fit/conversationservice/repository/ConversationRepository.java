package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Conversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, String> {
    Optional<Conversation> findByIdAndTenantId(String id, String tenantId);

    List<Conversation> findByAssignedAgentId(String assignedAgentId);
    Page<Conversation> findByAssignedAgentIdOrderByLastMessageSentAtDesc(String assignedAgentId, Pageable pageable);
    @Query("SELECT c FROM Conversation c WHERE c.contactId = :contactId AND c.status != 'RESOLVED' ORDER BY c.createdAt DESC")
    List<Conversation> findActiveConversationsByContactId(@Param("contactId") String contactId);

    long countByAssignedAgentIdAndStatusNot(String assignedAgentId, iuh.fit.conversationservice.model.ConversationStatus status);

    @Modifying
    @Query("UPDATE Conversation c SET c.contactId = :newContactId WHERE c.contactId = :oldContactId")
    int reassignContactId(@Param("oldContactId") String oldContactId, @Param("newContactId") String newContactId);
}
