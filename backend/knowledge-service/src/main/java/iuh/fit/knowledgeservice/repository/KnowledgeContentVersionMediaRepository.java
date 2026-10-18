package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeContentVersionMedia;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeContentVersionMediaRepository extends JpaRepository<KnowledgeContentVersionMedia, String> {
    @EntityGraph(attributePaths = "asset")
    List<KnowledgeContentVersionMedia> findByVersionIdOrderByDisplayOrderAsc(String versionId);

    void deleteByVersionId(String versionId);

    long countByAsset_Id(String assetId);
}
