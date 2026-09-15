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
    private static final String QDRANT_URL = "http://localhost:6333";

    private static final long OUTBOX_WAIT_MS = 20_000;
    private static final long QDRANT_WAIT_MS = 30_000;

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
        assertEquals(ContentStatus.PUBLISHED, content.getStatus());
        assertTrue(content.isFinEnabled(), "phải lấy defaultFinEnabled=true của source");
        assertFalse(content.isCopilotEnabled(), "defaultCopilotEnabled=false của source, không được tự bật");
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

        SourceContentUpserter.PageOutcome outcome = upserter.upsertPage(
                tenantId, "tester", source, "https://example.invalid/page2", "Title v2", "Body v2 đã đổi thật sự", false);

        assertEquals(SourceContentUpserter.PageOutcome.UPDATED, outcome);

        KnowledgeContent reloaded = contentRepository.findByIdAndTenantId(contentId, tenantId).orElseThrow();
        assertEquals("Body v2 đã đổi thật sự", reloaded.getBody(), "Postgres phải phản ánh nội dung mới");
        assertEquals(ContentStatus.PUBLISHED, reloaded.getStatus());

        long versionCount = versionRepository.findByContentIdOrderByCreatedAtDesc(contentId).size();
        assertEquals(2, versionCount, "phải có 2 version (PUBLISH lúc tạo + EDIT lúc ghi đè) -- đi qua updateContent(), không bỏ qua snapshot");

        long publishedOutboxRows = outboxRepository.findAll().stream()
                .filter(e -> e.getAggregateId().equals(contentId)).count();
        assertEquals(2, publishedOutboxRows, "phải bắn lại event lần 2 để re-index");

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
