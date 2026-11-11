package iuh.fit.knowledgeservice.repository;

import iuh.fit.knowledgeservice.model.SourceSyncRun;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface SourceSyncRunRepository extends JpaRepository<SourceSyncRun, String> {

    List<SourceSyncRun> findBySourceIdOrderByCreatedAtDesc(String sourceId, Pageable pageable);

    Optional<SourceSyncRun> findByIdAndTenantId(String id, String tenantId);

    boolean existsBySourceIdAndStatusIn(String sourceId, List<SourceSyncRunStatus> statuses);

    @Query("""
            SELECT r
              FROM SourceSyncRun r
              JOIN FETCH r.source
             WHERE r.status IN :statuses
               AND COALESCE(r.startedAt, r.createdAt) < :cutoff
            """)
    List<SourceSyncRun> findStaleActiveRuns(
            @Param("statuses") List<SourceSyncRunStatus> statuses,
            @Param("cutoff") LocalDateTime cutoff);

    void deleteBySourceId(String sourceId);

    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
            UPDATE SourceSyncRun r
               SET r.status = iuh.fit.knowledgeservice.model.SourceSyncRunStatus.RUNNING,
                   r.startedAt = :now
             WHERE r.id = :runId
               AND r.status = iuh.fit.knowledgeservice.model.SourceSyncRunStatus.PENDING
            """)
    int claimRun(@Param("runId") String runId, @Param("now") LocalDateTime now);
}
