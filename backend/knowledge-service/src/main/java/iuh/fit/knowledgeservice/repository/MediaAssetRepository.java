package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.MediaAsset;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface MediaAssetRepository extends JpaRepository<MediaAsset, String> {
    Optional<MediaAsset> findByTenantIdAndSha256(String tenantId, String sha256);

    Optional<MediaAsset> findByIdAndTenantId(String id, String tenantId);

    List<MediaAsset> findTop20ByOcrStatusOrderByCreatedAtAsc(
            iuh.fit.knowledgeservice.model.OcrStatus ocrStatus, Pageable pageable);

    @Query("""
            SELECT a FROM MediaAsset a
             WHERE a.createdAt < :cutoff
               AND NOT EXISTS (SELECT 1 FROM ContentMedia cm WHERE cm.asset.id = a.id)
               AND NOT EXISTS (SELECT 1 FROM KnowledgeContentVersionMedia cvm WHERE cvm.asset.id = a.id)
            """)
    List<MediaAsset> findOrphansOlderThan(@Param("cutoff") LocalDateTime cutoff, Pageable pageable);
}
