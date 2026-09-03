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

/**
 * Giai đoạn D6 (knowledge-w1-master-execution-plan-v1.0.md, §4.5 v0.1) --
 * thân của một lần sync, chạy NỀN.
 *
 * <p>Giai đoạn B3 (knowledge-b3-source-connector-interface-plan-v0.1.md) --
 * tách phần "lấy nội dung như thế nào" ra {@link SourceConnector} theo từng
 * {@link ConnectorKind} (xem {@code service.connector}). Lớp này chỉ còn giữ
 * phần orchestration DÙNG CHUNG cho mọi connector: claim run, dispatch, phân
 * loại SUCCEEDED/PARTIAL/FAILED, và circuit breaker (H3). Thêm connector mới
 * (GitHub, Google Drive...) = thêm 1 {@code @Component} implement
 * {@link SourceConnector} mới, KHÔNG sửa file này.
 *
 * <p>Ràng buộc kiến trúc quan trọng: method {@code @Async} KHÔNG được
 * {@code @Transactional}. Mọi thao tác DB đi qua bean khác
 * ({@link SourceSyncRunService}, {@code SourceContentUpserter}) để proxy
 * transaction của Spring thực sự áp dụng -- đúng bẫy self-invocation đã gặp
 * ở Epic 1.7 và giải bằng cách tách {@code KnowledgeContentBulkService}.
 *
 * <p>Bean này cố ý KHÔNG phụ thuộc {@code KnowledgeSourceService} (chiều
 * ngược lại mới đúng: service kích hoạt runner) -- tránh phụ thuộc vòng.
 */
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

    /** Giai đoạn H3 -- số lần FAILED liên tiếp trước khi tự tắt auto-sync. */
    static final int CONSECUTIVE_FAILURES_TO_BREAK = 3;

    @Async(AsyncConfig.SOURCE_SYNC_EXECUTOR)
    public void run(String runId, String tenantId, String sourceId, String userId) {
        // Claim ở tầng DB: 0 dòng = instance khác đã giành được -> bỏ qua im
        // lặng, KHÔNG log lỗi (đó là hành vi đúng, không phải sự cố).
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
        // Không để FAILED mà lastError null -- UI chỉ thấy chữ "FAILED" trống
        // trơn thì người dùng phải mò log server (đúng lỗi đã vá ở Giai đoạn
        // D cho PARTIAL). Ca found=0 không đi qua vòng lặp trang nên không có
        // firstPageError nào để mượn, phải tự viết lý do.
        if (status == SourceSyncRunStatus.FAILED && firstPageError == null) {
            firstPageError = "Không lấy được trang nào từ nguồn (kiểm tra URL, robots.txt và khả năng truy cập)";
        }
        runService.finish(runId, counters, status, firstPageError);
        // Source vẫn ACTIVE khi PARTIAL: crawl được phần lớn trang không phải
        // là "nguồn hỏng". FAILED (ở đây hoặc ở nhánh catch của run()) mới
        // đặt BROKEN -- và đó cũng là thứ nuôi ngắt mạch H3.
        markSource(source, status == SourceSyncRunStatus.FAILED ? SourceSyncStatus.BROKEN : SourceSyncStatus.ACTIVE,
                firstPageError);
    }

    /**
     * Phân loại kết quả một lần crawl đã chạy tới cuối.
     *
     * <p>SỬA LỖI phát hiện khi thi công H3: bản Giai đoạn D chỉ có
     * {@code failed > 0 ? PARTIAL : SUCCEEDED}, nên một nguồn hỏng HOÀN TOÀN
     * (domain không tồn tại, site chặn sạch bot, mọi hop bị SsrfGuard chặn)
     * vẫn kết thúc PARTIAL và source vẫn ACTIVE. "PARTIAL" nghĩa là lấy được
     * phần lớn trang -- 0/1 hay 0/12 trang không phải là "phần lớn". Hệ quả
     * trước khi sửa: nguồn chết trông vẫn khoẻ, và ngắt mạch H3 (đếm FAILED
     * liên tiếp) sẽ KHÔNG BAO GIỜ nổ đúng cho ca mà §H Xác nhận #4 mô tả --
     * chính là "trỏ nguồn vào domain không tồn tại". Dấu vết của lỗi này đã
     * nằm sẵn trong nhật ký Giai đoạn D ("3 run PARTIAL mà lastError đều
     * null" lúc chạy 3 ca SSRF) nhưng lúc đó chỉ vá phần lastError.
     */
    private static SourceSyncRunStatus classify(SourceSyncRunService.RunCounters counters) {
        if (counters.found > 0 && counters.failed == counters.found) {
            return SourceSyncRunStatus.FAILED;
        }
        // Không phát hiện được trang nào VÀ cũng không bỏ qua trang nào:
        // discovery không lấy nổi sitemap/trang seed. Khác hẳn ca found=0 vì
        // include/exclude lọc hết (skipped > 0) -- đó là cấu hình chưa đúng,
        // không phải nguồn hỏng.
        if (counters.found == 0 && counters.skipped == 0) {
            return SourceSyncRunStatus.FAILED;
        }
        // Mọi trang đều SKIPPED_ALREADY_PUBLISHED (nguồn autoPublish=false đã
        // publish hết) rơi vào đây -> SUCCEEDED, đúng: đó là trạng thái ổn
        // định bình thường, không phải sự cố.
        return counters.failed > 0 ? SourceSyncRunStatus.PARTIAL : SourceSyncRunStatus.SUCCEEDED;
    }

    /**
     * Đọc LẠI source từ DB trước khi ghi thay vì lưu entity đã nạp ở đầu
     * {@link #run}: giữa hai mốc đó là cả lần crawl (có thể hàng phút), thừa
     * thời gian để người dùng sửa nguồn hoặc
     * {@link SourceSyncScheduler} dời {@code nextSyncAt}. Lưu bản cũ sẽ ghi
     * đè im lặng những thay đổi đó -- riêng với {@code nextSyncAt} thì hậu
     * quả là mốc lịch bị lùi về giá trị cũ đã quá hạn và nguồn bị sync lại
     * ngay chu kỳ kế tiếp.
     */
    private void markSource(KnowledgeSource source, SourceSyncStatus status, String error) {
        try {
            KnowledgeSource fresh = sourceRepository
                    .findByIdAndTenantId(source.getId(), source.getTenantId())
                    .orElse(null);
            if (fresh == null) {
                return;
            }
            fresh.setSyncStatus(status);
            fresh.setLastError(error);
            if (status == SourceSyncStatus.ACTIVE) {
                fresh.setLastSyncedAt(java.time.LocalDateTime.now());
            }
            // Giai đoạn H3 -- ngắt mạch. Đặt ở đây (chứ không phải trong
            // scheduler) để cờ tắt NGAY khi lần hỏng thứ 3 kết thúc, không
            // phải đợi tới chu kỳ poll sau; và để chuỗi hỏng của lần bấm tay
            // cũng được tính -- nguồn hỏng thì hỏng với cả hai lối.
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
