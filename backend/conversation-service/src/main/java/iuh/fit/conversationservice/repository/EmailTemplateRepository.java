package iuh.fit.conversationservice.repository;

import iuh.fit.conversationservice.dto.response.EmailTemplateTypeCount;
import iuh.fit.conversationservice.model.AutoReplyTriggerType;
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
public interface EmailTemplateRepository extends JpaRepository<EmailTemplate, String> {

    List<EmailTemplate> findByTenantIdAndTemplateTypeAndActiveTrueOrderByCreatedAtDesc(
            String tenantId, EmailTemplateType templateType, Boolean active);

    List<EmailTemplate> findByTenantIdAndTemplateTypeOrderByCreatedAtDesc(
            String tenantId, EmailTemplateType templateType);

    List<EmailTemplate> findByTenantIdOrderByCreatedAtDesc(String tenantId);

    Page<EmailTemplate> findByTenantId(String tenantId, Pageable pageable);

    Page<EmailTemplate> findByTenantIdAndTemplateType(
            String tenantId, EmailTemplateType templateType, Pageable pageable);

    Page<EmailTemplate> findByTenantIdAndActive(
            String tenantId, Boolean active, Pageable pageable);

    Page<EmailTemplate> findByTenantIdAndTemplateTypeAndActive(
            String tenantId, EmailTemplateType templateType, Boolean active, Pageable pageable);

    @Query("""
            SELECT t
            FROM EmailTemplate t
            WHERE t.tenantId = :tenantId
              AND (:templateType IS NULL OR t.templateType = :templateType)
              AND (
                :triggerContext IS NULL
                OR t.triggerContext IS NULL
                OR t.triggerContext = :triggerContext
              )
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
            @Param("triggerContext") AutoReplyTriggerType triggerContext,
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

    /**
     * Lấy danh sách template phù hợp để chọn khi tạo / sửa Auto Reply Rule.
     * Điều kiện:
     *   - templateType = AUTO_REPLY, active = true
     *   - triggerContext khớp chính xác với triggerType của rule (exact match)
     *     HOẶC triggerContext = GENERAL (wildcard — hiển thị cho mọi rule)
     *   - Nếu không truyền triggerContext → trả về toàn bộ AUTO_REPLY active
     * Sắp xếp: exact match trước, GENERAL sau, rồi theo tên.
     */
    @Query("""
            SELECT t
            FROM EmailTemplate t
            WHERE t.tenantId = :tenantId
              AND t.templateType = 'AUTO_REPLY'
              AND t.active = true
              AND (
                :triggerContext IS NULL
                OR t.triggerContext = :triggerContext
                OR t.triggerContext = 'GENERAL'
              )
            ORDER BY
                CASE
                    WHEN :triggerContext IS NOT NULL AND t.triggerContext = :triggerContext THEN 0
                    WHEN t.triggerContext = 'GENERAL' OR t.triggerContext IS NULL          THEN 1
                    ELSE 2
                END ASC,
                t.name ASC
            """)
    List<EmailTemplate> findForRule(
            @Param("tenantId") String tenantId,
            @Param("triggerContext") AutoReplyTriggerType triggerContext
    );
}
