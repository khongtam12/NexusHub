package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeContentVersionRepository extends JpaRepository<KnowledgeContentVersion, String> {
    List<KnowledgeContentVersion> findByContentIdOrderByCreatedAtDesc(String contentId);

    java.util.Optional<KnowledgeContentVersion> findTopByContentIdOrderByCreatedAtDesc(String contentId);

    void deleteByContentId(String contentId);
}
