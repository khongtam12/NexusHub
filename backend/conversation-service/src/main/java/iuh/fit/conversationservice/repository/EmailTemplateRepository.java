package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.dto.response.EmailTemplateResponse;
import iuh.fit.conversationservice.dto.response.EmailTemplateTypeCount;
import iuh.fit.conversationservice.model.EmailTemplate;
import iuh.fit.conversationservice.model.EmailTemplateType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

@Repository
public interface EmailTemplateRepository extends JpaRepository<EmailTemplate,String> {
    List<EmailTemplate> findByTenantIdAndTemplateTypeAndActiveTrueOrderByCreatedAtDesc(String tenantId, EmailTemplateType templateType, Boolean active);

    List<EmailTemplate> findByTenantIdAndTemplateTypeOrderByCreatedAtDesc(String tenantId, EmailTemplateType templateType);

    List<EmailTemplate> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Page<EmailTemplate> findByTenantId(
            String tenantId,
            Pageable pageable
    );

    Page<EmailTemplate> findByTenantIdAndTemplateType(
            String tenantId,
            EmailTemplateType templateType,
            Pageable pageable
    );

    Page<EmailTemplate> findByTenantIdAndActive(
            String tenantId,
            Boolean active,
            Pageable pageable
    );

    Page<EmailTemplate> findByTenantIdAndTemplateTypeAndActive(
            String tenantId,
            EmailTemplateType templateType,
            Boolean active,
            Pageable pageable
    );

    @Query("""
        SELECT t
        FROM EmailTemplate t
        WHERE t.tenantId = :tenantId
          AND (:templateType IS NULL OR t.templateType = :templateType)
          AND (:active IS NULL OR t.active = :active)
          AND (
            :search = ''
            OR LOWER(t.name) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(t.subject) LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(COALESCE(t.description, '')) LIKE LOWER(CONCAT('%', :search, '%'))
          )
    """)
    Page<EmailTemplate> searchTemplates(
            @Param("tenantId") String tenantId,
            @Param("templateType") EmailTemplateType templateType,
            @Param("active") Boolean active,
            @Param("search") String search,
            Pageable pageable
    );

    long countByTenantId(String tenantId);

    long countByTenantIdAndActive(String tenantId, Boolean active);

    @Query("""
        SELECT t.templateType AS templateType, COUNT(t) AS count
        FROM EmailTemplate t
        WHERE t.tenantId = :tenantId
        GROUP BY t.templateType
    """)
    List<EmailTemplateTypeCount> countByType(String tenantId);
}
