package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Giai đoạn G2 (knowledge-w1-master-execution-plan-v1.0.md, §Ràng buộc bắt
 * buộc của G1/G2) -- test SỐNG, không mock: dựng {@code @SpringBootTest} thật
 * (kết nối đúng Postgres/RabbitMQ mà container Docker đang dùng, port
 * publish ra host per docker-compose), chạy qua {@link SourceContentUpserter}
 * + {@link KnowledgeContentService} thật, KHÔNG gọi thẳng
 * {@code contentRepository.save()} ở bất kỳ đâu trong test này -- đúng cách
 * mà production code phải đi.
 *
 * <p>Cố ý ĐẶT TÊN {@code *IT} (không phải {@code *Test}) để Surefire mặc
 * định KHÔNG chạy trong {@code mvn test} thường (include pattern chỉ khớp
 * {@code *Test/*Tests/Test*}) -- test này cần cả Postgres lẫn RabbitMQ thật
 * đang chạy (docker compose), không phải lúc nào cũng có sẵn. Chạy tay bằng
 * {@code mvn -Dtest=SourceContentUpserterG2IT test}.
 *
 * <p>Cổng G kiểm chứng #3 đòi hỏi thấy CHUNK Qdrant đổi thật, không chỉ proxy
 * (số outbox row) -- {@code waitUntilOutboxPublished()} chờ NGAY TRONG
 * PROCESS test này (bộ {@code KnowledgeOutboxPublisher.@Scheduled} của chính
 * context Spring test, cùng 1 JVM/đồng hồ với dòng vừa ghi -- không đụng
 * tới lịch của container Docker, tránh hẳn lớp lỗi lệch múi giờ
 * host-JVM-viết-so-với-container-JVM-đọc phát hiện lúc soát tay 2026-08-29:
 * {@code LocalDateTime.now()} chạy trên host Windows ra giờ ĐỊA PHƯƐNG
 * (ICT, UTC+7) trong khi container luôn chạy UTC -- ghi {@code next_retry_at}
 * từ host rồi để CONTAINER so sánh sẽ lố ~7 tiếng, không bao giờ tới lượt.
 * Test dưới đây không có vấn đề đó vì producer và {@code @Scheduled} consumer
 * là CÙNG 1 JVM).
 */
@SpringBootTest
class SourceContentUpserterG2IT {

    @Autowired
    private SourceContentUpserter upserter;
    @Autowired
    private KnowledgeContentService contentService;
    @Autowired
    private KnowledgeSourceRepository sourceRepository;
    @Autowired
    private KnowledgeContentRepository contentRepository;
    @Autowired
    private KnowledgeContentVersionRepository versionRepository;
    @Autowired
    private KnowledgeOutboxEventRepository outboxRepository;

    // Phải là UUID THẬT, không phải chuỗi có tiền tố -- ai-service
    // (rabbitmq_subscriber.py -> knowledge_sync.py::handle_content_changed())
    // gọi thẳng UUID(event.tenant_id), tiền tố "g2-it-" (thử ban đầu) làm nó
    // ValueError rồi rơi vào DLQ. Phát hiện lúc soát tay Qdrant (2026-08-29)
    // -- không phải bug của G, chỉ là fixture test chọn sai định dạng.
    private final String tenantId = UUID.randomUUID().toString();
    private final Set<String> createdSourceIds = new LinkedHashSet<>();

    @AfterEach
    void cleanup() {
        for (String sourceId : createdSourceIds) {
            for (KnowledgeContent c : contentRepository.findByTenantIdAndSourceId(tenantId, sourceId)) {
                versionRepository.findByContentIdOrderByCreatedAtDesc(c.getId())
                        .forEach(v -> versionRepository.deleteById(v.getId()));
                outboxRepository.findAll().stream()
                        .filter(e -> e.getAggregateId().equals(c.getId()))
                        .forEach(e -> outboxRepository.deleteById(e.getId()));
                contentRepository.deleteById(c.getId());
            }
        }
        sourceRepository.deleteAllById(createdSourceIds);
        deleteVectorDocsForTenant();
    }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    // Port publish ra host theo docker-compose (docker ps: 6333/9200) -- test
    // này chạy trên HOST (mvn), không phải trong container, nên gọi qua
    // localhost, không qua tên service nội bộ docker.
    private static final String QDRANT_URL = "http://localhost:6333";

    // Nới từ 8s/10s lên 20s/30s (2026-08-29, lúc thi công Giai đoạn H): chạy
    // RIÊNG từng test thì 10s luôn đủ, nhưng chạy cả lớp thì 3 test bắn event
    // nối đuôi nhau và ai-service xử lý tuần tự -- mỗi content phải chờ gọi
    // embedding (nhà cung cấp ngoài, vài giây) trước khi ghi Qdrant, nên test
    // thứ 2/3 thường xuyên vượt 10s và fail dù đường đi hoàn toàn đúng.
    // Đây là chờ CÓ ĐIỀU KIỆN (poll rồi thoát ngay khi thấy), nên nới trần
    // không làm test chậm đi ở ca thành công.
    private static final long OUTBOX_WAIT_MS = 20_000;
    private static final long QDRANT_WAIT_MS = 30_000;

    /** Chờ NGAY TRONG process này -- xem javadoc đầu file vì sao không đụng lịch container. */
    private void waitUntilOutboxPublished(String contentId, int expectedCount) throws InterruptedException {
        long deadline = System.currentTimeMillis() + OUTBOX_WAIT_MS;
        while (System.currentTimeMillis() < deadline) {
            long publishedCount = outboxRepository.findAll().stream()
                    .filter(e -> e.getAggregateId().equals(contentId) && e.getStatus() == OutboxStatus.PUBLISHED)
                    .count();
            if (publishedCount >= expectedCount) {
                return;
            }
            Thread.sleep(200);
        }
        fail("Outbox không PUBLISHED trong " + OUTBOX_WAIT_MS + "ms cho contentId=" + contentId);
    }

    /** Poll Qdrant tới khi thấy 1 điểm của tenant này có payload.content chứa `expectedSubstring`. */
    private void waitUntilQdrantChunkContains(String expectedSubstring) throws Exception {
        long deadline = System.currentTimeMillis() + QDRANT_WAIT_MS;
        String lastSeen = null;
        while (System.currentTimeMillis() < deadline) {
            String body = """
                    {"filter":{"must":[{"key":"tenant_id","match":{"value":"%s"}}]},"limit":20,"with_payload":true}
                    """.formatted(tenantId);
            HttpRequest req = HttpRequest.newBuilder(URI.create(QDRANT_URL + "/collections/kb_chunks/points/scroll"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            lastSeen = resp.body();
            if (lastSeen.contains(expectedSubstring)) {
                return;
            }
            Thread.sleep(400);
        }
        fail("Không thấy chunk chứa \"" + expectedSubstring + "\" trong Qdrant sau " + QDRANT_WAIT_MS
                + "ms. Lần đọc cuối: " + lastSeen);
    }

    /** Dọn dẹp chunk Qdrant/OpenSearch của tenant test này (đồng bộ lúc sync là bất đồng bộ, không có gì để xoá cũng không sao). */
    private void deleteVectorDocsForTenant() {
        try {
            String filterBody = """
                    {"filter":{"must":[{"key":"tenant_id","match":{"value":"%s"}}]}}
                    """.formatted(tenantId);
            HttpRequest qdrantDelete = HttpRequest.newBuilder(URI.create(QDRANT_URL + "/collections/kb_chunks/points/delete"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(filterBody))
                    .build();
            HTTP.send(qdrantDelete, HttpResponse.BodyHandlers.discarding());

            String osQuery = """
                    {"query":{"term":{"tenant_id":"%s"}}}
                    """.formatted(tenantId);
            HttpRequest osDelete = HttpRequest.newBuilder(URI.create("http://localhost:9200/kb_chunks/_delete_by_query"))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(osQuery))
                    .build();
            HTTP.send(osDelete, HttpResponse.BodyHandlers.discarding());
        } catch (Exception e) {
            // Dọn dẹp phụ, không quan trọng bằng phần Postgres đã xoá ở trên.
            System.err.println("Không dọn được vector docs cho tenant " + tenantId + ": " + e.getMessage());
        }
    }

    private KnowledgeSource newSource(boolean autoPublish, boolean defaultFin) {
        KnowledgeSource source = sourceRepository.save(KnowledgeSource.builder()
                .tenantId(tenantId)
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .name("G2 IT source")
                .config("{\"url\":\"https://example.invalid\"}")
                .contentType(ContentType.PUBLIC_ARTICLE)
                .autoPublish(autoPublish)
                .defaultFinEnabled(defaultFin)
                .defaultCopilotEnabled(false)
                .build());
        createdSourceIds.add(source.getId());
        return source;
    }

    @Test
    void autoPublishTrue_createsPublishedDirectly_withDefaultFinEnabled_andOutboxRow() throws Exception {
        KnowledgeSource source = newSource(true, true);

        SourceContentUpserter.PageOutcome outcome = upserter.upsertPage(
                tenantId, "tester", source, "https://example.invalid/page1", "Title v1", "Body v1", true);
        assertEquals(SourceContentUpserter.PageOutcome.CREATED, outcome);

        List<KnowledgeContent> saved = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId());
        assertEquals(1, saved.size());
        KnowledgeContent content = saved.get(0);
        // G2 -- tạo mới qua source autoPublish=true phải ra PUBLISHED thẳng,
        // không phải DRAFT chờ duyệt (khác hành vi mặc định của D).
        assertEquals(ContentStatus.PUBLISHED, content.getStatus());
        assertTrue(content.isFinEnabled(), "phải lấy defaultFinEnabled=true của source");
        assertFalse(content.isCopilotEnabled(), "defaultCopilotEnabled=false của source, không được tự bật");
        // Rào an toàn G1/G2 -- auto-publish KHÔNG có nghĩa "không cần ai xem
        // lại", reviewStatus vẫn phải PENDING_REVIEW.
        assertEquals(ReviewStatus.PENDING_REVIEW, content.getReviewStatus());
        assertNotNull(content.getPublishedAt());

        boolean hasOutboxRow = outboxRepository.findAll().stream()
                .anyMatch(e -> e.getAggregateId().equals(content.getId()));
        assertTrue(hasOutboxRow, "phải ghi outbox row để ai-service đồng bộ chỉ mục -- KHÔNG được contentRepository.save() thẳng bỏ qua đồng bộ (lỗi lớp B0-A)");

        waitUntilOutboxPublished(content.getId(), 1);
        waitUntilQdrantChunkContains("Body v1");
    }

    @Test
    void autoPublishTrue_overwritesAlreadyPublishedContent_whenSourceChanges() throws Exception {
        KnowledgeSource source = newSource(true, true);

        upserter.upsertPage(tenantId, "tester", source, "https://example.invalid/page2", "Title v1", "Body v1 nội dung gốc", true);
        String contentId = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId()).get(0).getId();
        waitUntilOutboxPublished(contentId, 1);
        waitUntilQdrantChunkContains("Body v1 nội dung gốc");

        // Site nguồn đổi nội dung -- sync lại với body khác, cùng externalRef.
        SourceContentUpserter.PageOutcome outcome = upserter.upsertPage(
                tenantId, "tester", source, "https://example.invalid/page2", "Title v2", "Body v2 đã đổi thật sự", false);

        // G2 -- khác hành vi Giai đoạn D (SKIPPED_ALREADY_PUBLISHED): source
        // autoPublish=true phải cho ghi đè.
        assertEquals(SourceContentUpserter.PageOutcome.UPDATED, outcome);

        KnowledgeContent reloaded = contentRepository.findByIdAndTenantId(contentId, tenantId).orElseThrow();
        assertEquals("Body v2 đã đổi thật sự", reloaded.getBody(), "Postgres phải phản ánh nội dung mới");
        assertEquals(ContentStatus.PUBLISHED, reloaded.getStatus());

        long versionCount = versionRepository.findByContentIdOrderByCreatedAtDesc(contentId).size();
        assertEquals(2, versionCount, "phải có 2 version (PUBLISH lúc tạo + EDIT lúc ghi đè) -- đi qua updateContent(), không bỏ qua snapshot");

        long publishedOutboxRows = outboxRepository.findAll().stream()
                .filter(e -> e.getAggregateId().equals(contentId)).count();
        assertEquals(2, publishedOutboxRows, "phải bắn lại event lần 2 để re-index");

        // Kiểm chứng #3 của Cổng G, phần quan trọng nhất: CHUNK Qdrant phải
        // thật sự đổi nội dung, không chỉ Postgres.
        waitUntilOutboxPublished(contentId, 2);
        waitUntilQdrantChunkContains("Body v2 đã đổi thật sự");
    }

    @Test
    void autoPublishFalse_regressionUnchanged_draftThenSkipped() {
        KnowledgeSource source = newSource(false, false);

        SourceContentUpserter.PageOutcome createOutcome = upserter.upsertPage(
                tenantId, "tester", source, "https://example.invalid/page3", "Title", "Body", true);
        assertEquals(SourceContentUpserter.PageOutcome.CREATED, createOutcome);

        KnowledgeContent created = contentRepository.findByTenantIdAndSourceId(tenantId, source.getId()).get(0);
        // Kiểm chứng #1 của Cổng G -- hành vi cũ (Giai đoạn D) không đổi.
        assertEquals(ContentStatus.DRAFT, created.getStatus(), "autoPublish=false (mặc định) phải giữ nguyên hành vi cũ: ra DRAFT");
        assertFalse(created.isFinEnabled());

        contentService.publishContent(tenantId, created.getId(), "tester");

        SourceContentUpserter.PageOutcome secondOutcome = upserter.upsertPage(
                tenantId, "tester", source, "https://example.invalid/page3", "Title", "Body đổi sau khi publish", false);
        assertEquals(SourceContentUpserter.PageOutcome.SKIPPED_ALREADY_PUBLISHED, secondOutcome,
                "autoPublish=false: không tự ghi đè bản đã publish, đúng luật D");

        KnowledgeContent reloaded = contentRepository.findByIdAndTenantId(created.getId(), tenantId).orElseThrow();
        assertEquals("Body", reloaded.getBody(), "body không được đổi khi bị SKIPPED_ALREADY_PUBLISHED");
    }
}
