package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface KnowledgeSourceRepository extends JpaRepository<KnowledgeSource, String>,
        JpaSpecificationExecutor<KnowledgeSource> {
    List<KnowledgeSource> findByTenantId(String tenantId);

    long countByTenantId(String tenantId);

    @Query("select coalesce(sum(source.sourceSizeBytes), 0) from KnowledgeSource source where source.tenantId = :tenantId")
    long sumSourceSizeBytesByTenantId(@Param("tenantId") String tenantId);

    long countByTenantIdAndSyncStatus(String tenantId, SourceSyncStatus syncStatus);

    Optional<KnowledgeSource> findByIdAndTenantId(String id, String tenantId);

    boolean existsByTenantIdAndConnectorKindAndNormalizedName(
            String tenantId, ConnectorKind connectorKind, String normalizedName);

    boolean existsByTenantIdAndConnectorKindAndNormalizedNameAndIdNot(
            String tenantId, ConnectorKind connectorKind, String normalizedName, String id);

    List<KnowledgeSource> findByTenantIdAndConnectorKind(String tenantId, ConnectorKind connectorKind);

    List<KnowledgeSource> findByTenantIdAndConnectorKindAndSourceSizeBytes(
            String tenantId, ConnectorKind connectorKind, long sourceSizeBytes);

    List<KnowledgeSource> findByTenantIdAndFolderIdIn(String tenantId, List<String> folderIds);

    @Query("""
            SELECT s FROM KnowledgeSource s
             WHERE s.autoSyncEnabled = true
               AND s.nextSyncAt IS NOT NULL
               AND s.nextSyncAt <= :now
             ORDER BY s.nextSyncAt ASC
            """)
    List<KnowledgeSource> findDueForAutoSync(@Param("now") LocalDateTime now, Pageable pageable);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE KnowledgeSource s
               SET s.nextSyncAt = :nextSyncAt
             WHERE s.id = :id
               AND s.autoSyncEnabled = true
               AND s.nextSyncAt IS NOT NULL
               AND s.nextSyncAt <= :now
            """)
    int claimForAutoSync(@Param("id") String id, @Param("now") LocalDateTime now,
            @Param("nextSyncAt") LocalDateTime nextSyncAt);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE KnowledgeSource s
               SET s.lastContentId = :contentId
             WHERE s.id = :id
               AND s.tenantId = :tenantId
            """)
    int updateLastContentId(@Param("id") String id, @Param("tenantId") String tenantId,
            @Param("contentId") String contentId);
}
