package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentMedia;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ContentMediaRepository extends JpaRepository<ContentMedia, String> {
    List<ContentMedia> findByContentId(String contentId);

    List<ContentMedia> findByAssetId(String assetId);

    long countByAssetId(String assetId);

    boolean existsByContentIdAndAssetId(String contentId, String assetId);

    void deleteByContentId(String contentId);
}
