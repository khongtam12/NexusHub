package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.AutoReplyLogStatus;
import iuh.fit.conversationservice.model.EmailAutoReplyLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;

@Repository
public interface EmailAutoReplyLogRepository extends JpaRepository<EmailAutoReplyLog, String> {

    boolean existsByTenantIdAndConversationIdAndRuleIdAndStatus(
            String tenantId,
            String conversationId,
            String ruleId,
            AutoReplyLogStatus status
    );

    boolean existsByTenantIdAndRecipientEmailAndRuleIdAndStatusAndCreatedAtAfter(
            String tenantId,
            String recipientEmail,
            String ruleId,
            AutoReplyLogStatus status,
            LocalDateTime after
    );

    boolean existsByTenantIdAndConversationIdAndRuleIdAndCreatedAtAfter(
            String tenantId,
            String conversationId,
            String ruleId,
            LocalDateTime after
    );
    boolean existsByTenantIdAndConversationIdAndRuleIdAndStatusAndCreatedAtAfter(
            String tenantId,
            String conversationId,
            String ruleId,
            AutoReplyLogStatus status,
            LocalDateTime after
    );
}
