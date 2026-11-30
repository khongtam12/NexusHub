package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface KnowledgeContentVersionRepository extends JpaRepository<KnowledgeContentVersion, String> {
    List<KnowledgeContentVersion> findByContentIdOrderByCreatedAtDesc(String contentId);

    java.util.Optional<KnowledgeContentVersion> findTopByContentIdOrderByCreatedAtDesc(String contentId);

    java.util.Optional<KnowledgeContentVersion> findFirstByContentIdAndTriggerTypeAndStatusSnapshotOrderByCreatedAtDescIdDesc(
            String contentId, VersionTrigger triggerType, ContentStatus statusSnapshot);

    void deleteByContentId(String contentId);
}
