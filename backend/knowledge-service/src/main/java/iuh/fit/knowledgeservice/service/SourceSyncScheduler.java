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

/**
 * Giai đoạn H2 (knowledge-w1-master-execution-plan-v1.0.md §H) -- website
 * đổi thì KB đổi theo, không cần ai nhớ bấm Sync.
 *
 * <p>Bean này CỐ Ý mỏng: nó chỉ quyết định "nguồn nào tới hạn" rồi đẩy sang
 * đúng đường đi đã có của lần sync bấm tay ({@link SourceSyncRunService}
 * tạo run PENDING, {@link SourceSyncRunner} chạy nền). Không có nhánh crawl
 * riêng cho lịch -- một đường crawl thứ hai là cách chắc chắn để phần lịch
 * sự (nhịp 1s/host, robots.txt, SSRF) lệch khỏi phần bấm tay theo thời gian.
 *
 * <p>KHÔNG {@code @Transactional} ở bất kỳ method nào của class này: vòng
 * lặp có thể đẩy nhiều việc vào executor và một transaction ôm cả vòng lặp
 * sẽ giữ connection vô ích. Phần cần nguyên tử nằm gọn trong
 * {@link KnowledgeSourceRepository#claimForAutoSync} (tự có transaction
 * riêng ở tầng repository).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SourceSyncScheduler {

    /** Giá trị {@code SourceSyncRun.triggeredBy} cho run do lịch tạo ra. */
    public static final String TRIGGERED_BY_SCHEDULER = "SCHEDULER";

    /**
     * Trần số nguồn xử lý mỗi chu kỳ. Executor crawl chỉ có 2 luồng +
     * hàng đợi 20 ({@code AsyncConfig}); vượt hàng đợi là
     * {@code TaskRejectedException}. 10 để luôn còn chỗ trống cho lần sync
     * bấm tay -- người đang ngồi trước màn hình được ưu tiên hơn lịch nền.
     */
    private static final int MAX_SOURCES_PER_CYCLE = 10;

    private final KnowledgeSourceRepository sourceRepository;
    private final SourceSyncRunService runService;
    private final SourceSyncRunner syncRunner;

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
                // 1 nguồn hỏng không được làm chết cả chu kỳ -- các nguồn còn
                // lại vẫn phải tới lượt.
                log.warn("Auto-sync: không kích hoạt được nguồn {}: {}", source.getId(), e.getMessage());
            }
        }
    }

    private void trigger(KnowledgeSource source, LocalDateTime now) {
        int intervalMinutes = source.getSyncIntervalMinutes() != null
                ? source.getSyncIntervalMinutes()
                : KnowledgeSourceService.MIN_SYNC_INTERVAL_MINUTES;

        // Dời lịch TRƯỚC khi chạy, không phải sau. Đây vừa là claim (0 dòng =
        // instance khác đã giành) vừa là chốt chặn: nếu lần crawl này chết
        // giữa chừng mà mốc chưa được dời thì mọi chu kỳ sau đều thấy nguồn
        // "tới hạn" và bắn lại liên tục mỗi phút.
        if (sourceRepository.claimForAutoSync(source.getId(), now, now.plusMinutes(intervalMinutes)) == 0) {
            log.debug("Auto-sync: nguồn {} đã được instance khác giành", source.getId());
            return;
        }

        // Sync bấm tay đang chạy dở -> bỏ qua chu kỳ này (mốc đã dời ở trên,
        // chu kỳ sau sẽ tới lượt). Không xếp hàng chờ: nội dung đang được cập
        // nhật sẵn rồi, chạy thêm một lượt nữa ngay sau đó là phí.
        if (runService.hasActiveRun(source.getId())) {
            log.info("Auto-sync: nguồn {} đang có run chạy dở, bỏ qua chu kỳ này", source.getId());
            return;
        }

        String runId = runService.createPendingRun(source.getTenantId(), source.getId(), TRIGGERED_BY_SCHEDULER);
        syncRunner.run(runId, source.getTenantId(), source.getId(), TRIGGERED_BY_SCHEDULER);
        log.info("Auto-sync: đã tạo run {} cho nguồn {}", runId, source.getId());
    }
}
