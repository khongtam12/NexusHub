package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentMedia;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface ContentMediaRepository extends JpaRepository<ContentMedia, String> {
    @EntityGraph(attributePaths = "asset")
    List<ContentMedia> findByContentIdAndAsset_TenantIdAndAsset_IdIn(
            String contentId, String tenantId, Collection<String> assetIds);

    @EntityGraph(attributePaths = "asset")
    List<ContentMedia> findByContentId(String contentId);

    @EntityGraph(attributePaths = "asset")
    List<ContentMedia> findByContentIdOrderByDisplayOrderAsc(String contentId);

    List<ContentMedia> findByAsset_Id(String assetId);

    long countByAsset_Id(String assetId);

    boolean existsByContentIdAndAsset_Id(String contentId, String assetId);

    Optional<ContentMedia> findByContentIdAndAsset_Id(String contentId, String assetId);

    void deleteByContentId(String contentId);
}
