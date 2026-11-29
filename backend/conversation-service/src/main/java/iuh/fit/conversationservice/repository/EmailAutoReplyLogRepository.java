package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.AutoReplyLogStatus;
import iuh.fit.conversationservice.model.EmailAutoReplyLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    @Modifying
    @Query("UPDATE EmailAutoReplyLog l SET l.template = null WHERE l.template.id = :templateId")
    int detachTemplate(@Param("templateId") String templateId);
}
