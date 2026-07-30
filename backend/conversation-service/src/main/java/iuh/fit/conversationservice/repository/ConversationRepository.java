package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Conversation;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation, String> {
    List<Conversation> findByAssignedAgentId(String assignedAgentId);
    Page<Conversation> findByAssignedAgentIdOrderByLastMessageSentAtDesc(String assignedAgentId, Pageable pageable);
}
