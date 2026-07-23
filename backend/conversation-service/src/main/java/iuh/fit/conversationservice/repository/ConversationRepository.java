package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.Conversation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface ConversationRepository extends JpaRepository<Conversation,String> {
}
