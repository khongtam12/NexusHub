package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.ConversationStateTransition;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ConversationStateTransitionRepository extends JpaRepository<ConversationStateTransition, String> {
}
