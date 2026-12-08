package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface KnowledgeContentRepository extends JpaRepository<KnowledgeContent, String>,
        JpaSpecificationExecutor<KnowledgeContent> {
    Optional<KnowledgeContent> findByIdAndTenantId(String id, String tenantId);

    List<KnowledgeContent> findByTenantId(String tenantId);

    List<KnowledgeContent> findByTenantIdAndFolderId(String tenantId, String folderId);

    List<KnowledgeContent> findByTenantIdAndFolderIdIn(String tenantId, List<String> folderIds);

    List<KnowledgeContent> findByTenantIdAndStatus(String tenantId, ContentStatus status);

    List<KnowledgeContent> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    List<KnowledgeContent> findByTenantIdAndTranslationGroupId(String tenantId, String translationGroupId);

    List<KnowledgeContent> findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
            String tenantId, ContentType type, ContentStatus status);

    Optional<KnowledgeContent> findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
            String id, String tenantId, ContentType type, ContentStatus status);

    boolean existsByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
            String id, String tenantId, ContentType type, ContentStatus status);

    @Query("""
            SELECT c FROM KnowledgeContent c
            WHERE c.tenantId = :tenantId
              AND c.type = iuh.fit.knowledgeservice.model.ContentType.PUBLIC_ARTICLE
              AND c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED
              AND c.helpcenterEnabled = true
              AND (LOWER(function('unaccent', c.title)) LIKE :pattern ESCAPE '\\'
                   OR LOWER(function('unaccent', c.body)) LIKE :pattern ESCAPE '\\')
            ORDER BY CASE WHEN LOWER(function('unaccent', c.title)) LIKE :pattern ESCAPE '\\' THEN 0 ELSE 1 END,
                     c.publishedAt DESC
            """)
    List<KnowledgeContent> searchPublicHelpCenter(@Param("tenantId") String tenantId,
            @Param("pattern") String pattern, Pageable pageable);

    /**
     * Full-text search over title and body ({@code search_vector}, migration V18), ranked by relevance with
     * title words weighted above body words. {@code tsQuery} must be built from letters and digits only,
     * see {@code KnowledgePublicContentService.toPrefixTsQuery}.
     */
    @Query(value = """
            SELECT c.* FROM knowledge_contents c, to_tsquery('simple', :tsQuery) q
            WHERE c.tenant_id = :tenantId
              AND c.type = 'PUBLIC_ARTICLE'
              AND c.status = 'PUBLISHED'
              AND c.helpcenter_enabled = true
              AND c.search_vector @@ q
            ORDER BY ts_rank(c.search_vector, q, 1) DESC, c.published_at DESC NULLS LAST
            LIMIT :limit
            """, nativeQuery = true)
    List<KnowledgeContent> fullTextSearchPublicHelpCenter(@Param("tenantId") String tenantId,
            @Param("tsQuery") String tsQuery, @Param("limit") int limit);

    List<KnowledgeContent> findByTenantIdAndSourceId(String tenantId, String sourceId);

    Optional<KnowledgeContent> findFirstByTenantIdAndSourceIdOrderByUpdatedAtDesc(
            String tenantId, String sourceId);

    Optional<KnowledgeContent> findByTenantIdAndSourceIdAndExternalRef(
            String tenantId, String sourceId, String externalRef);

    Optional<KnowledgeContent> findFirstByTenantIdAndSourceIdAndExternalRefIsNullOrderByCreatedAtAsc(
            String tenantId, String sourceId);

    long countByTenantIdAndSourceIdAndPendingHashIsNotNull(String tenantId, String sourceId);

    @Query("""
            SELECT c.type AS type, c.sourceId AS sourceId,
                   SUM(CASE WHEN c.status <> iuh.fit.knowledgeservice.model.ContentStatus.ARCHIVED THEN 1L ELSE 0L END) AS totalActive,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.finEnabled = true THEN 1L ELSE 0L END) AS finCount,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.copilotEnabled = true THEN 1L ELSE 0L END) AS copilotCount,
                   SUM(CASE WHEN c.status = iuh.fit.knowledgeservice.model.ContentStatus.PUBLISHED AND c.helpcenterEnabled = true AND c.type = iuh.fit.knowledgeservice.model.ContentType.PUBLIC_ARTICLE THEN 1L ELSE 0L END) AS helpcenterCount
            FROM KnowledgeContent c
            WHERE c.tenantId = :tenantId
            GROUP BY c.type, c.sourceId
            """)
    List<ContentCountProjection> countByTypeAndSource(@Param("tenantId") String tenantId);
}
