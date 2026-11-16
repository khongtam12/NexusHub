package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.ContentGapSuggestion;
import iuh.fit.knowledgeservice.model.GapSuggestionStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ContentGapSuggestionRepository extends JpaRepository<ContentGapSuggestion, String> {
    List<ContentGapSuggestion> findByTenantIdAndStatusOrderByImpactScoreDesc(String tenantId, GapSuggestionStatus status);

    List<ContentGapSuggestion> findByTenantIdOrderByImpactScoreDesc(String tenantId);

    Optional<ContentGapSuggestion> findByIdAndTenantId(String id, String tenantId);

    List<ContentGapSuggestion> findByTenantIdAndIdIn(String tenantId, List<String> ids);

    long countByTenantIdAndStatus(String tenantId, GapSuggestionStatus status);
}
