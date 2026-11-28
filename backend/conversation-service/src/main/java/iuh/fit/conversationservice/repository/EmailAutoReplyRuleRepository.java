package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.model.AutoReplyTriggerType;
import iuh.fit.conversationservice.model.EmailAutoReplyRule;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmailAutoReplyRuleRepository extends JpaRepository<EmailAutoReplyRule,String> {
    List<EmailAutoReplyRule> findByTenantIdAndEnabledTrueAndTriggerTypeOrderByPriorityAsc(
            String tenantId,
            AutoReplyTriggerType triggerType
    );

    Page<EmailAutoReplyRule> findByTenantIdAndNameContainingIgnoreCase(
            String tenantId,
            String name,
            Pageable pageable
    );

    Page<EmailAutoReplyRule> findByTenantIdAndEnabledAndNameContainingIgnoreCase(
            String tenantId,
            Boolean enabled,
            String name,
            Pageable pageable
    );
    List<EmailAutoReplyRule> findByTenantIdAndEnabledTrueOrderByPriorityAsc(
            String tenantId
    );

    long countByTemplate_Id(String templateId);
}
