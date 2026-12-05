package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.config.AsyncConfig;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.connector.SourceConnector;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Component
public class SourceSyncRunner {

    private final SourceSyncRunService runService;
    private final KnowledgeSourceRepository sourceRepository;
    private final Map<ConnectorKind, SourceConnector> connectorsByKind;

    public SourceSyncRunner(SourceSyncRunService runService, KnowledgeSourceRepository sourceRepository,
            List<SourceConnector> connectors) {
        this.runService = runService;
        this.sourceRepository = sourceRepository;
        this.connectorsByKind = new EnumMap<>(ConnectorKind.class);
        for (SourceConnector connector : connectors) {
            this.connectorsByKind.put(connector.kind(), connector);
        }
    }

    static final int CONSECUTIVE_FAILURES_TO_BREAK = 3;

    @Async(AsyncConfig.SOURCE_SYNC_EXECUTOR)
    public void run(String runId, String tenantId, String sourceId, String userId) {
        if (!runService.claim(runId)) {
            log.debug("Run {} đã được instance khác giành, bỏ qua", runId);
            return;
        }

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        KnowledgeSource source = sourceRepository.findByIdAndTenantId(sourceId, tenantId).orElse(null);
        if (source == null) {
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, "Source không còn tồn tại");
            return;
        }

        SourceConnector connector = connectorsByKind.get(source.getConnectorKind());
        if (connector == null) {
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED,
                    "Connector chưa hỗ trợ: " + source.getConnectorKind()
                            + " (chỉ PDF_UPLOAD/WEBSITE_CRAWL, OAuth connector hoãn)");
            markSource(source, SourceSyncStatus.BROKEN, "Connector chưa hỗ trợ: " + source.getConnectorKind());
            return;
        }

        try {
            String firstPageError = connector.sync(runId, tenantId, userId, source, counters);
            finishOk(runId, counters, source, firstPageError);
        } catch (OutOfMemoryError error) {
            String message = "PDF processing exceeded the available memory; retry after reducing large embedded images";
            log.error("Sync run {} exhausted the Java heap", runId, error);
            // Error is not an Exception. Without this branch the run remains
            // RUNNING and a new source remains UNVERIFIED forever.
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, message);
            markSource(source, SourceSyncStatus.BROKEN, message);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, "Bị ngắt giữa chừng");
        } catch (Exception e) {
            log.warn("Sync run {} thất bại: {}", runId, e.getMessage());
            runService.finish(runId, counters, SourceSyncRunStatus.FAILED, e.getMessage());
            markSource(source, SourceSyncStatus.BROKEN, e.getMessage());
        }
    }

    private void finishOk(String runId, SourceSyncRunService.RunCounters counters, KnowledgeSource source,
            String firstPageError) {
        SourceSyncRunStatus status = classify(counters);
        SyncFailureReason reason = null;
        if (status == SourceSyncRunStatus.FAILED) {
            reason = SyncFailureReason.fromSkips(counters.skipReasons, counters.failed).orElse(null);
            if (firstPageError == null) {
                firstPageError = reason != null
                        ? "Mọi trang đều bị bỏ qua: " + counters.skipReasons
                        : "Không lấy được trang nào từ nguồn (kiểm tra URL, robots.txt và khả năng truy cập)";
            }
        }
        runService.finish(runId, counters, status, firstPageError, reason);
        markSource(source, status == SourceSyncRunStatus.FAILED ? SourceSyncStatus.BROKEN : SourceSyncStatus.ACTIVE,
                firstPageError, reason);
    }

    /** A run that kept no page at all (every page skipped, failed, or none found) has failed. */
    static SourceSyncRunStatus classify(SourceSyncRunService.RunCounters counters) {
        int kept = counters.created + counters.updated + counters.unchanged + counters.changedButSkipped;
        if (kept == 0) {
            return SourceSyncRunStatus.FAILED;
        }
        return counters.failed > 0 ? SourceSyncRunStatus.PARTIAL : SourceSyncRunStatus.SUCCEEDED;
    }

    private void markSource(KnowledgeSource source, SourceSyncStatus status, String error) {
        markSource(source, status, error, null);
    }

    private void markSource(KnowledgeSource source, SourceSyncStatus status, String error,
            SyncFailureReason reason) {
        try {
            KnowledgeSource fresh = sourceRepository
                    .findByIdAndTenantId(source.getId(), source.getTenantId())
                    .orElse(null);
            if (fresh == null) {
                return;
            }
            fresh.setSyncStatus(status);
            if (error == null || error.isBlank()) {
                fresh.setLastError(null);
                fresh.setPublicErrorCode(null);
                fresh.setInternalDiagnostic(null);
            } else {
                fresh.setPublicErrorCode(status == SourceSyncStatus.BROKEN ? "SYNC_FAILED" : "SYNC_PARTIAL");
                fresh.setLastError(status == SourceSyncStatus.BROKEN
                        ? "The source could not be synchronized. Check its configuration and try again."
                        : "Some content could not be synchronized. Review the source and try again.");
                fresh.setInternalDiagnostic(error.length() > 8000 ? error.substring(0, 8000) : error);
            }
            if (reason != null) {
                fresh.setPublicErrorCode(reason.code());
                fresh.setLastError(reason.message());
            }
            if (status == SourceSyncStatus.ACTIVE) {
                fresh.setLastSyncedAt(java.time.LocalDateTime.now());
            }
            if (status == SourceSyncStatus.BROKEN && fresh.isAutoSyncEnabled()
                    && runService.hasConsecutiveFailures(fresh.getId(), CONSECUTIVE_FAILURES_TO_BREAK)) {
                fresh.setAutoSyncEnabled(false);
                fresh.setNextSyncAt(null);
                log.warn("Ngắt mạch auto-sync cho nguồn {}: {} lần FAILED liên tiếp. Lỗi cuối: {}",
                        fresh.getId(), CONSECUTIVE_FAILURES_TO_BREAK, error);
            }
            sourceRepository.save(fresh);
        } catch (Exception e) {
            log.warn("Không cập nhật được trạng thái source {}: {}", source.getId(), e.getMessage());
        }
    }
}
