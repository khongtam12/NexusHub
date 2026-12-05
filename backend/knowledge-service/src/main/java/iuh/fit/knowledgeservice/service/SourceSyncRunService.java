package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.dto.response.SourceSyncRunResponse;
import iuh.fit.knowledgeservice.model.SourceSyncRun;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class SourceSyncRunService {

    private final SourceSyncRunRepository runRepository;
    private final KnowledgeSourceRepository sourceRepository;

    private static final List<SourceSyncRunStatus> ACTIVE_STATUSES =
            List.of(SourceSyncRunStatus.PENDING, SourceSyncRunStatus.RUNNING);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<LinkedHashMap<String, Integer>> SKIP_REASONS_TYPE = new TypeReference<>() {
    };
    static final String STALE_RUN_ERROR = "The content check stopped unexpectedly. Run it again.";

    @Transactional(readOnly = true)
    public boolean hasActiveRun(String sourceId) {
        return runRepository.existsBySourceIdAndStatusIn(sourceId, ACTIVE_STATUSES);
    }

    @Transactional
    public int recoverStaleRuns(LocalDateTime cutoff) {
        List<SourceSyncRun> staleRuns = runRepository.findStaleActiveRuns(ACTIVE_STATUSES, cutoff);
        LocalDateTime now = LocalDateTime.now();
        for (SourceSyncRun run : staleRuns) {
            run.setStatus(SourceSyncRunStatus.FAILED);
            run.setFinishedAt(now);
            run.setLastError(STALE_RUN_ERROR);
            run.setPublicErrorCode("SYNC_INTERRUPTED");
            run.setInternalDiagnostic("Run exceeded the active-run timeout and was recovered as stale");
            var source = run.getSource();
            source.setSyncStatus(iuh.fit.knowledgeservice.model.SourceSyncStatus.BROKEN);
            source.setLastError(STALE_RUN_ERROR);
            source.setPublicErrorCode("SYNC_INTERRUPTED");
            source.setInternalDiagnostic("Run exceeded the active-run timeout and was recovered as stale");
            sourceRepository.save(source);
        }
        runRepository.saveAll(staleRuns);
        return staleRuns.size();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String createPendingRun(String tenantId, String sourceId, String triggeredBy) {
        SourceSyncRun run = SourceSyncRun.builder()
                .tenantId(tenantId)
                // getReferenceById -- chi can khoa ngoai de ghi, khong nap ca source.
                .source(sourceRepository.getReferenceById(sourceId))
                .status(SourceSyncRunStatus.PENDING)
                .triggeredBy(triggeredBy)
                .build();
        return runRepository.save(run).getId();
    }

    @Transactional
    public boolean claim(String runId) {
        return runRepository.claimRun(runId, LocalDateTime.now()) > 0;
    }

    @Transactional
    public void saveProgress(String runId, RunCounters counters) {
        runRepository.findById(runId).ifPresent(run -> {
            counters.applyTo(run);
            runRepository.save(run);
        });
    }

    @Transactional
    public void finish(String runId, RunCounters counters, SourceSyncRunStatus status, String lastError) {
        finish(runId, counters, status, lastError, null);
    }

    /**
     * @param reason user-facing explanation replacing the generic failure message, or {@code null}
     */
    @Transactional
    public void finish(String runId, RunCounters counters, SourceSyncRunStatus status, String lastError,
            SyncFailureReason reason) {
        runRepository.findById(runId).ifPresent(run -> {
            counters.applyTo(run);
            run.setStatus(status);
            run.setFinishedAt(LocalDateTime.now());
            if (lastError == null || lastError.isBlank()) {
                run.setLastError(null);
                run.setPublicErrorCode(null);
                run.setInternalDiagnostic(null);
            } else {
                run.setPublicErrorCode(status == SourceSyncRunStatus.PARTIAL ? "SYNC_PARTIAL" : "SYNC_FAILED");
                run.setLastError(status == SourceSyncRunStatus.PARTIAL
                        ? "Some content could not be synchronized. Review the source and try again."
                        : "The source could not be synchronized. Check its configuration and try again.");
                run.setInternalDiagnostic(limit(lastError, 8000));
            }
            if (reason != null) {
                run.setPublicErrorCode(reason.code());
                run.setLastError(reason.message());
            }
            runRepository.save(run);
        });
    }

    @Transactional(readOnly = true)
    public boolean hasConsecutiveFailures(String sourceId, int threshold) {
        List<SourceSyncRun> recent =
                runRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, PageRequest.of(0, threshold));
        return recent.size() >= threshold
                && recent.stream().allMatch(run -> run.getStatus() == SourceSyncRunStatus.FAILED);
    }

    @Transactional(readOnly = true)
    public List<SourceSyncRunResponse> listRuns(String tenantId, String sourceId, int limit) {
        return runRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, PageRequest.of(0, Math.min(limit, 50)))
                .stream()
                .filter(run -> run.getTenantId().equals(tenantId))
                .map(SourceSyncRunService::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public SourceSyncRunResponse getRun(String tenantId, String runId) {
        return runRepository.findByIdAndTenantId(runId, tenantId)
                .map(SourceSyncRunService::toResponse)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Sync run not found: " + runId));
    }

    public static SourceSyncRunResponse toResponse(SourceSyncRun run) {
        return SourceSyncRunResponse.builder()
                .id(run.getId())
                .sourceId(run.getSource().getId())
                .status(run.getStatus())
                .pagesFound(run.getPagesFound())
                .pagesCreated(run.getPagesCreated())
                .pagesUpdated(run.getPagesUpdated())
                .pagesUnchanged(run.getPagesUnchanged())
                .pagesSkipped(run.getPagesSkipped())
                .pagesChangedButSkipped(run.getPagesChangedButSkipped())
                .pagesFailed(run.getPagesFailed())
                .pagesMissing(run.getPagesMissing())
                .imagesFound(run.getImagesFound())
                .imagesMirrored(run.getImagesMirrored())
                .imagesSkipped(run.getImagesSkipped())
                .videosSkipped(run.getVideosSkipped())
                .pagesFlagged(run.getPagesFlagged())
                .skipReasons(readSkipReasons(run.getSkipReasons()))
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .lastError(run.getLastError())
                .publicErrorCode(run.getPublicErrorCode())
                .triggeredBy(run.getTriggeredBy())
                .createdAt(run.getCreatedAt())
                .build();
    }

    static String writeSkipReasons(Map<String, Integer> reasons) {
        if (reasons == null || reasons.isEmpty()) return null;
        try {
            return JSON.writeValueAsString(reasons);
        } catch (JsonProcessingException e) {
            log.warn("Could not serialize skip reasons {}: {}", reasons, e.getMessage());
            return null;
        }
    }

    static Map<String, Integer> readSkipReasons(String json) {
        if (json == null || json.isBlank()) return Map.of();
        try {
            return JSON.readValue(json, SKIP_REASONS_TYPE);
        } catch (JsonProcessingException e) {
            log.warn("Could not parse skip reasons '{}': {}", json, e.getMessage());
            return Map.of();
        }
    }

    private static String limit(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) return value;
        return value.substring(0, maxLength);
    }

    public static class RunCounters {
        public int found;
        public int created;
        public int updated;
        public int unchanged;
        public int skipped;
        public int changedButSkipped;
        public int failed;
        public int missing;
        public int imagesFound;
        public int imagesMirrored;
        public int imagesSkipped;
        public int videosSkipped;
        public int flagged;
        public final Map<String, Integer> skipReasons = new LinkedHashMap<>();

        public void skip(String reason) {
            skipped++;
            skipReasons.merge(reason, 1, Integer::sum);
        }

        public void skip(String reason, int count) {
            if (count <= 0) return;
            skipped += count;
            skipReasons.merge(reason, count, Integer::sum);
        }

        void applyTo(SourceSyncRun run) {
            run.setPagesFound(found);
            run.setPagesCreated(created);
            run.setPagesUpdated(updated);
            run.setPagesUnchanged(unchanged);
            run.setPagesSkipped(skipped);
            run.setPagesChangedButSkipped(changedButSkipped);
            run.setPagesFailed(failed);
            run.setPagesMissing(missing);
            run.setImagesFound(imagesFound);
            run.setImagesMirrored(imagesMirrored);
            run.setImagesSkipped(imagesSkipped);
            run.setVideosSkipped(videosSkipped);
            run.setPagesFlagged(flagged);
            run.setSkipReasons(writeSkipReasons(skipReasons));
        }
    }
}
