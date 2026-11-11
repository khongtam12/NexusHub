package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
@RequiredArgsConstructor
public class SourceSyncScheduler {

    public static final String TRIGGERED_BY_SCHEDULER = "SCHEDULER";

    private static final int MAX_SOURCES_PER_CYCLE = 10;
    private static final int STALE_RUN_MINUTES = 30;

    private final KnowledgeSourceRepository sourceRepository;
    private final SourceSyncRunService runService;
    private final SourceSyncRunner syncRunner;

    @Scheduled(fixedDelayString = "${app.source-sync.recovery-ms:60000}")
    public void recoverStaleRuns() {
        int recovered = runService.recoverStaleRuns(
                LocalDateTime.now().minusMinutes(STALE_RUN_MINUTES));
        if (recovered > 0) {
            log.warn("Marked {} stale source sync run(s) as failed", recovered);
        }
    }

    @Scheduled(fixedDelayString = "${app.source-sync.poll-ms:60000}")
    public void triggerDueSources() {
        LocalDateTime now = LocalDateTime.now();
        List<KnowledgeSource> due =
                sourceRepository.findDueForAutoSync(now, PageRequest.of(0, MAX_SOURCES_PER_CYCLE));
        if (due.isEmpty()) {
            return;
        }
        log.info("Auto-sync: {} nguồn tới hạn", due.size());
        for (KnowledgeSource source : due) {
            try {
                trigger(source, now);
            } catch (Exception e) {
                log.warn("Auto-sync: không kích hoạt được nguồn {}: {}", source.getId(), e.getMessage());
            }
        }
    }

    private void trigger(KnowledgeSource source, LocalDateTime now) {
        int intervalMinutes = source.getSyncIntervalMinutes() != null
                ? source.getSyncIntervalMinutes()
                : KnowledgeSourceService.MIN_SYNC_INTERVAL_MINUTES;

        if (sourceRepository.claimForAutoSync(source.getId(), now, now.plusMinutes(intervalMinutes)) == 0) {
            log.debug("Auto-sync: nguồn {} đã được instance khác giành", source.getId());
            return;
        }

        if (runService.hasActiveRun(source.getId())) {
            log.info("Auto-sync: nguồn {} đang có run chạy dở, bỏ qua chu kỳ này", source.getId());
            return;
        }

        String runId = runService.createPendingRun(source.getTenantId(), source.getId(), TRIGGERED_BY_SCHEDULER);
        syncRunner.run(runId, source.getTenantId(), source.getId(), TRIGGERED_BY_SCHEDULER);
        log.info("Auto-sync: đã tạo run {} cho nguồn {}", runId, source.getId());
    }
}
