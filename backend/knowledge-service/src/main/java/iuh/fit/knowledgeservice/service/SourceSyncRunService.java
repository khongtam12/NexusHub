package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.response.SourceSyncRunResponse;
import iuh.fit.knowledgeservice.model.SourceSyncRun;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Giai đoạn D5/D6 -- vòng đời của {@link SourceSyncRun}, tách thành bean
 * RIÊNG có chủ đích.
 *
 * <p>Lý do tách (không phải thừa thãi): {@code SourceSyncRunner.run()} là
 * {@code @Async}, chạy ở luồng khác. Mọi thao tác DB nó cần phải nằm ở bean
 * KHÁC để proxy {@code @Transactional} của Spring thực sự áp dụng -- gọi
 * {@code this.someTransactionalMethod()} từ trong cùng class sẽ BỎ QUA proxy
 * và mất transaction. Đây đúng là bẫy self-invocation đã gặp ở Epic 1.7 và
 * được giải bằng cách tách {@code KnowledgeContentBulkService}.
 *
 * <p>Mỗi method ở đây là 1 transaction NGẮN, độc lập. Cố ý không mở 1
 * transaction dài ôm cả lần crawl: crawl 200 trang mất hàng phút, giữ 1
 * connection + 1 transaction suốt thời gian đó là cách chắc chắn làm cạn
 * pool và khoá bảng lâu vô ích.
 */
@Service
@RequiredArgsConstructor
public class SourceSyncRunService {

    private final SourceSyncRunRepository runRepository;

    /** Đang chạy = PENDING (chờ executor) hoặc RUNNING (đang crawl thật). */
    private static final List<SourceSyncRunStatus> ACTIVE_STATUSES =
            List.of(SourceSyncRunStatus.PENDING, SourceSyncRunStatus.RUNNING);

    @Transactional(readOnly = true)
    public boolean hasActiveRun(String sourceId) {
        return runRepository.existsBySourceIdAndStatusIn(sourceId, ACTIVE_STATUSES);
    }

    /**
     * REQUIRES_NEW: dòng PENDING phải commit NGAY, trước khi
     * {@code SourceSyncRunner.run()} chạy ở luồng khác. Nếu để nó nằm trong
     * transaction của caller, luồng async có thể claim trước lúc commit và
     * thấy 0 dòng -> run "biến mất" một cách im lặng.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String createPendingRun(String tenantId, String sourceId, String triggeredBy) {
        SourceSyncRun run = SourceSyncRun.builder()
                .tenantId(tenantId)
                .sourceId(sourceId)
                .status(SourceSyncRunStatus.PENDING)
                .triggeredBy(triggeredBy)
                .build();
        return runRepository.save(run).getId();
    }

    /** {@code false} = instance khác đã giành được run này; bỏ qua, không phải lỗi. */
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
        runRepository.findById(runId).ifPresent(run -> {
            counters.applyTo(run);
            run.setStatus(status);
            run.setFinishedAt(LocalDateTime.now());
            run.setLastError(lastError);
            runRepository.save(run);
        });
    }

    /**
     * Giai đoạn H3 -- ngắt mạch: {@code threshold} run gần nhất của nguồn
     * đều {@code FAILED}.
     *
     * <p>Suy ra từ chính bảng {@code source_sync_runs} thay vì nuôi một cột
     * đếm trên {@code KnowledgeSource}: cột đếm phải nhớ reset ở mọi lối
     * thành công (bấm tay, theo lịch, PARTIAL...) và quên đúng một lối là
     * nguồn bị tắt oan. Ở đây một lần chạy không-FAILED chen vào là chuỗi tự
     * đứt, không có state nào để lệch.
     *
     * <p>{@code PARTIAL} CỐ Ý không tính là hỏng: crawl được phần lớn trang
     * thì nguồn vẫn dùng được, tắt lịch vì vài trang 404 là phản ứng thái quá.
     */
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
                .sourceId(run.getSourceId())
                .status(run.getStatus())
                .pagesFound(run.getPagesFound())
                .pagesCreated(run.getPagesCreated())
                .pagesUpdated(run.getPagesUpdated())
                .pagesUnchanged(run.getPagesUnchanged())
                .pagesSkipped(run.getPagesSkipped())
                .pagesChangedButSkipped(run.getPagesChangedButSkipped())
                .pagesFailed(run.getPagesFailed())
                .pagesMissing(run.getPagesMissing())
                .startedAt(run.getStartedAt())
                .finishedAt(run.getFinishedAt())
                .lastError(run.getLastError())
                .triggeredBy(run.getTriggeredBy())
                .createdAt(run.getCreatedAt())
                .build();
    }

    /**
     * Bộ đếm giữ trong RAM suốt lần crawl, ghi xuống DB định kỳ. Tách khỏi
     * entity để luồng crawl không phải giữ 1 entity JPA "sống" ngoài
     * transaction (detached entity + lazy loading là nguồn lỗi im lặng).
     */
    public static class RunCounters {
        public int found;
        public int created;
        public int updated;
        public int unchanged;
        public int skipped;
        // Giai đoạn G0.1 -- tập con của skipped, xem javadoc SourceSyncRun.pagesChangedButSkipped.
        public int changedButSkipped;
        public int failed;
        public int missing;

        void applyTo(SourceSyncRun run) {
            run.setPagesFound(found);
            run.setPagesCreated(created);
            run.setPagesUpdated(updated);
            run.setPagesUnchanged(unchanged);
            run.setPagesSkipped(skipped);
            run.setPagesChangedButSkipped(changedButSkipped);
            run.setPagesFailed(failed);
            run.setPagesMissing(missing);
        }
    }
}
