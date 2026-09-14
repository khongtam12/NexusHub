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
        assertNull(off.getNextSyncAt());
    }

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
            assertEquals(SourceSyncRunStatus.FAILED, run.getStatus(),
                    "mọi trang đều lỗi thì cả run phải FAILED, không phải PARTIAL");
            assertNotNull(run.getLastError(), "FAILED phải kèm lý do, không để UI thấy chữ FAILED trống trơn");
        }

        KnowledgeSource broken = sourceRepository.findById(source.getId()).orElseThrow();
        assertFalse(broken.isAutoSyncEnabled(), "3 lần FAILED liên tiếp phải tự tắt auto-sync");
        assertEquals(SourceSyncStatus.BROKEN, broken.getSyncStatus());
        assertNotNull(broken.getLastError(), "phải giữ lý do ở last_error");
        assertNull(broken.getNextSyncAt(), "đã ngắt mạch thì không còn mốc kế tiếp");

        scheduler.triggerDueSources();
        Thread.sleep(500);
        assertEquals(SourceSyncRunner.CONSECUTIVE_FAILURES_TO_BREAK, runsOf(source.getId()).size(),
                "sau khi ngắt mạch, scheduler không được tạo thêm run");
    }
}
