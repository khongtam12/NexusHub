package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateSourceRequest;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.SourceSyncRun;
import iuh.fit.knowledgeservice.model.SourceSyncRunStatus;
import iuh.fit.knowledgeservice.model.SourceSyncStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.repository.SourceSyncRunRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Giai đoạn H (knowledge-w1-master-execution-plan-v1.0.md §H) -- 4/5 kiểm
 * chứng của Cổng H, chạy trên Postgres THẬT (cùng khuôn
 * {@link SourceContentUpserterG2IT}: tên {@code *IT} nên Surefire không tự
 * chạy trong {@code mvn test} thường; chạy tay bằng
 * {@code mvn -Dtest=SourceSyncSchedulerH2IT test}).
 *
 * <p>Kiểm chứng #5 ("không đốt tiền": 2 chu kỳ liên tiếp trên site không đổi
 * thì Qdrant không đổi) KHÔNG nằm ở đây -- nó cần một site thật và phải đo
 * {@code points_count} của Qdrant trước/sau, làm trực tiếp trên stack Docker.
 *
 * <p>{@code app.source-sync.poll-ms} bị đẩy lên 1 giờ có chủ đích: các test
 * dưới đây tự gọi {@link SourceSyncScheduler#triggerDueSources()} để kiểm
 * soát ĐÚNG thời điểm. Để nhịp 60s mặc định thì bộ đếm giờ nền có thể chen
 * vào giữa bài test ngắt mạch và tạo run thứ 4 không ai chờ.
 */
@SpringBootTest(properties = "app.source-sync.poll-ms=3600000")
class SourceSyncSchedulerH2IT {

    @Autowired
    private SourceSyncScheduler scheduler;
    @Autowired
    private KnowledgeSourceService sourceService;
    @Autowired
    private KnowledgeSourceRepository sourceRepository;
    @Autowired
    private SourceSyncRunRepository runRepository;

    private final String tenantId = UUID.randomUUID().toString();
    private final Set<String> createdSourceIds = new LinkedHashSet<>();

    @AfterEach
    void cleanup() {
        for (String sourceId : createdSourceIds) {
            runRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, PageRequest.of(0, 100))
                    .forEach(run -> runRepository.deleteById(run.getId()));
        }
        sourceRepository.deleteAllById(createdSourceIds);
    }

    /**
     * Host bắt buộc không phân giải được -- {@code .invalid} là TLD dành
     * riêng theo RFC 2606, không bao giờ tồn tại thật. Đây chính là ca mà §H
     * Xác nhận #4 mô tả ("trỏ nguồn vào domain không tồn tại").
     */
    private static final String DEAD_URL = "https://h-stage-does-not-resolve.invalid/docs";

    private KnowledgeSource newSource(String url) {
        KnowledgeSource source = sourceRepository.save(KnowledgeSource.builder()
                .tenantId(tenantId)
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name("H IT source")
                .config("{\"url\":\"" + url + "\",\"mode\":\"SINGLE_PAGE\"}")
                .contentType(ContentType.PUBLIC_ARTICLE)
                .build());
        createdSourceIds.add(source.getId());
        return source;
    }

    private List<SourceSyncRun> runsOf(String sourceId) {
        return runRepository.findBySourceIdOrderByCreatedAtDesc(sourceId, PageRequest.of(0, 100));
    }

    /** Chờ tới khi có đúng {@code expected} run và run mới nhất đã ở trạng thái cuối. */
    private SourceSyncRun awaitRunsSettled(String sourceId, int expected) throws InterruptedException {
        long deadline = System.currentTimeMillis() + 40_000;
        while (System.currentTimeMillis() < deadline) {
            List<SourceSyncRun> runs = runsOf(sourceId);
            if (runs.size() == expected && runs.get(0).getFinishedAt() != null) {
                return runs.get(0);
            }
            Thread.sleep(200);
        }
        return fail("Sau 40s vẫn chưa có " + expected + " run kết thúc cho source " + sourceId
                + " (hiện có: " + runsOf(sourceId).size() + ")");
    }

    // ---------------------------------------------------------------
    // Xác nhận #1 -- mốc đầu tiên được RẢI, không phải đúng now+interval
    // ---------------------------------------------------------------
    @Test
    void enablingAutoSync_spreadsFirstRunRandomlyInsideInterval() {
        int intervalMinutes = 60;
        List<LocalDateTime> marks = new ArrayList<>();

        for (int i = 0; i < 5; i++) {
            KnowledgeSource source = newSource(DEAD_URL);
            LocalDateTime before = LocalDateTime.now();
            sourceService.updateSource(tenantId, source.getId(), UpdateSourceRequest.builder()
                    .autoSyncEnabled(true)
                    .syncIntervalMinutes(intervalMinutes)
                    .build());
            LocalDateTime after = LocalDateTime.now();

            KnowledgeSource reloaded = sourceRepository.findById(source.getId()).orElseThrow();
            assertTrue(reloaded.isAutoSyncEnabled());
            assertEquals(intervalMinutes, reloaded.getSyncIntervalMinutes());
            LocalDateTime next = reloaded.getNextSyncAt();
            assertNotNull(next);
            assertTrue(next.isAfter(before), "nextSyncAt phải nằm SAU thời điểm bật: " + next);
            assertTrue(next.isBefore(after.plusMinutes(intervalMinutes)),
                    "nextSyncAt phải nằm TRONG khoảng interval, không phải đúng now+interval: " + next);
            marks.add(next);
        }

        // Bằng chứng thật sự có rải: 5 nguồn bật gần như cùng lúc mà mốc kế
        // tiếp khác nhau. Đặt cứng now+interval thì 5 giá trị này chỉ lệch
        // nhau vài mili giây và cả 5 sẽ nổ cùng một phút, mãi mãi.
        assertTrue(marks.stream().distinct().count() >= 4,
                "5 nguồn bật cùng lúc phải ra mốc khác nhau (rải ngẫu nhiên), nhận được: " + marks);
    }

    @Test
    void disablingAutoSync_clearsNextSyncMark() {
        KnowledgeSource source = newSource(DEAD_URL);
        sourceService.updateSource(tenantId, source.getId(), UpdateSourceRequest.builder()
                .autoSyncEnabled(true).syncIntervalMinutes(60).build());
        assertNotNull(sourceRepository.findById(source.getId()).orElseThrow().getNextSyncAt());

        sourceService.updateSource(tenantId, source.getId(),
                UpdateSourceRequest.builder().autoSyncEnabled(false).build());

        KnowledgeSource off = sourceRepository.findById(source.getId()).orElseThrow();
        assertFalse(off.isAutoSyncEnabled());
        // Mốc cũ phải bị xoá: giữ lại một mốc đã quá hạn thì lần bật lại sau
        // sẽ sync NGAY thay vì theo lịch mới.
        assertNull(off.getNextSyncAt());
    }

    // ---------------------------------------------------------------
    // Xác nhận #2 -- tới hạn thì scheduler tạo run triggered_by=SCHEDULER
    // ---------------------------------------------------------------
    @Test
    void dueSource_getsRunCreatedBySchedulerAndMarkIsPushedForward() throws Exception {
        KnowledgeSource source = newSource(DEAD_URL);
        source.setAutoSyncEnabled(true);
        source.setSyncIntervalMinutes(60);
        source.setNextSyncAt(LocalDateTime.now().minusMinutes(1));
        sourceRepository.save(source);

        LocalDateTime beforeTrigger = LocalDateTime.now();
        scheduler.triggerDueSources();

        SourceSyncRun run = awaitRunsSettled(source.getId(), 1);
        assertEquals(SourceSyncScheduler.TRIGGERED_BY_SCHEDULER, run.getTriggeredBy());

        // Mốc phải được dời TRƯỚC khi chạy, nếu không mọi chu kỳ sau đều thấy
        // nguồn "tới hạn" và bắn lại mỗi phút.
        KnowledgeSource reloaded = sourceRepository.findById(source.getId()).orElseThrow();
        assertNotNull(reloaded.getNextSyncAt());
        assertTrue(reloaded.getNextSyncAt().isAfter(beforeTrigger.plusMinutes(59)),
                "nextSyncAt phải nhảy lên ~now+60p, nhận được: " + reloaded.getNextSyncAt());
    }

    @Test
    void sourceNotDue_isLeftAlone() {
        KnowledgeSource source = newSource(DEAD_URL);
        source.setAutoSyncEnabled(true);
        source.setSyncIntervalMinutes(60);
        source.setNextSyncAt(LocalDateTime.now().plusMinutes(30));
        sourceRepository.save(source);

        scheduler.triggerDueSources();

        assertEquals(0, runsOf(source.getId()).size(), "chưa tới hạn thì không được tạo run nào");
    }

    // ---------------------------------------------------------------
    // Xác nhận #3 -- 2 instance không chạy chồng
    // ---------------------------------------------------------------
    /**
     * Thay cho việc dựng 2 container knowledge-service: cái quyết định thắng
     * thua KHÔNG nằm ở tiến trình mà ở câu {@code UPDATE ... WHERE
     * next_sync_at <= now} chạy trên CÙNG một Postgres. Hai luồng dưới đây
     * xuất phát cùng lúc (CyclicBarrier) và tranh đúng dòng đó, giống hệt
     * điều hai instance làm ở cùng một chu kỳ.
     */
    @Test
    void concurrentClaim_exactlyOneWinner() throws Exception {
        KnowledgeSource source = newSource(DEAD_URL);
        source.setAutoSyncEnabled(true);
        source.setSyncIntervalMinutes(60);
        LocalDateTime due = LocalDateTime.now().minusMinutes(1);
        source.setNextSyncAt(due);
        sourceRepository.save(source);

        LocalDateTime now = LocalDateTime.now();
        CyclicBarrier startTogether = new CyclicBarrier(2);
        AtomicInteger winners = new AtomicInteger();

        Runnable claimer = () -> {
            try {
                startTogether.await();
                if (sourceRepository.claimForAutoSync(source.getId(), now, now.plusMinutes(60)) > 0) {
                    winners.incrementAndGet();
                }
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        Thread a = new Thread(claimer);
        Thread b = new Thread(claimer);
        a.start();
        b.start();
        a.join(10_000);
        b.join(10_000);

        assertEquals(1, winners.get(), "đúng 1 instance được giành nguồn mỗi chu kỳ, không phải cả 2");
        assertEquals(0, runsOf(source.getId()).size(), "test này chỉ tranh claim, không tạo run");
    }

    /**
     * Không thuộc 5 kiểm chứng của §H -- đây là hồi quy cho một lỗi lộ ra
     * lúc DỌN dữ liệu sau khi chạy các bài trên: xoá nguồn qua API xong mà
     * {@code source_sync_runs} vẫn còn nguyên 12 dòng trỏ vào những nguồn
     * không còn tồn tại. Đặt bài test ở đây vì đây là nơi duy nhất có sẵn
     * đồ nghề tạo run thật.
     */
    @Test
    void deletingSource_alsoRemovesItsRunHistory() throws Exception {
        KnowledgeSource source = newSource(DEAD_URL);
        source.setAutoSyncEnabled(true);
        source.setSyncIntervalMinutes(60);
        source.setNextSyncAt(LocalDateTime.now().minusMinutes(1));
        sourceRepository.save(source);
        scheduler.triggerDueSources();
        awaitRunsSettled(source.getId(), 1);

        sourceService.deleteSource(tenantId, source.getId(), false);

        assertEquals(0, runsOf(source.getId()).size(),
                "xoá nguồn phải xoá luôn lịch sử run của nó -- không có FK cascade nào làm hộ");
    }

    // ---------------------------------------------------------------
    // Xác nhận #4 -- ngắt mạch sau 3 lần FAILED liên tiếp
    // ---------------------------------------------------------------
    @Test
    void threeConsecutiveFailedRuns_disableAutoSyncAndMarkBroken() throws Exception {
        KnowledgeSource source = newSource(DEAD_URL);
        source.setAutoSyncEnabled(true);
        source.setSyncIntervalMinutes(15);
        sourceRepository.save(source);

        for (int attempt = 1; attempt <= SourceSyncRunner.CONSECUTIVE_FAILURES_TO_BREAK; attempt++) {
            KnowledgeSource current = sourceRepository.findById(source.getId()).orElseThrow();
            assertTrue(current.isAutoSyncEnabled(),
                    "ngắt mạch không được nổ sớm -- lần " + attempt + " phải vẫn đang bật");
            current.setNextSyncAt(LocalDateTime.now().minusMinutes(1));
            sourceRepository.save(current);

            scheduler.triggerDueSources();
            SourceSyncRun run = awaitRunsSettled(source.getId(), attempt);
            // Đây là phần SỬA LỖI đi kèm H3: trước đó một nguồn hỏng hoàn
            // toàn vẫn ra PARTIAL, nên chuỗi FAILED không bao giờ hình thành.
            assertEquals(SourceSyncRunStatus.FAILED, run.getStatus(),
                    "mọi trang đều lỗi thì cả run phải FAILED, không phải PARTIAL");
            assertNotNull(run.getLastError(), "FAILED phải kèm lý do, không để UI thấy chữ FAILED trống trơn");
        }

        KnowledgeSource broken = sourceRepository.findById(source.getId()).orElseThrow();
        assertFalse(broken.isAutoSyncEnabled(), "3 lần FAILED liên tiếp phải tự tắt auto-sync");
        assertEquals(SourceSyncStatus.BROKEN, broken.getSyncStatus());
        assertNotNull(broken.getLastError(), "phải giữ lý do ở last_error");
        assertNull(broken.getNextSyncAt(), "đã ngắt mạch thì không còn mốc kế tiếp");

        // Đã tắt thì chu kỳ sau không được đụng tới nữa -- đó chính là mục
        // đích của ngắt mạch: thôi đập vào một nguồn đã hỏng.
        scheduler.triggerDueSources();
        Thread.sleep(500);
        assertEquals(SourceSyncRunner.CONSECUTIVE_FAILURES_TO_BREAK, runsOf(source.getId()).size(),
                "sau khi ngắt mạch, scheduler không được tạo thêm run");
    }
}
