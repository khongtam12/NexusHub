package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.EmailAutoReplyRule;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface EmailAutoReplyRuleRepository extends JpaRepository<EmailAutoReplyRule,String> {
}
