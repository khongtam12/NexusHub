package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.HtmlContentExtractor;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.CrawlConfig;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.UrlNormalizer;
import iuh.fit.knowledgeservice.service.crawl.WebCrawler;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Giai đoạn B3 (knowledge-b3-source-connector-interface-plan-v0.1.md, D4) --
 * tách nguyên văn từ {@code SourceSyncRunner.syncWebsite()} (Giai đoạn D6).
 * Hành vi giữ y hệt, chỉ đổi chỗ ở.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebsiteCrawlConnector implements SourceConnector {

    /** Ghi tiến độ xuống DB sau mỗi N trang -- UI poll 2s cần thấy số nhích. */
    private static final int PROGRESS_FLUSH_EVERY = 5;

    private final SourceSyncRunService runService;
    private final SourceContentUpserter upserter;
    private final WebCrawler webCrawler;
    private final SafeHttpFetcher fetcher;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.WEBSITE_CRAWL;
    }

    @Override
    public String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        CrawlConfig config = CrawlConfig.parse(objectMapper, source.getConfig());
        WebCrawler.DiscoveryResult discovery = webCrawler.discover(config);

        counters.found = discovery.pages().size();
        counters.skipped += discovery.skippedByRobots() + discovery.skippedByFilter();
        runService.saveProgress(runId, counters);

        // Bug tìm thấy khi bàn về việc lọc seed theo includePatterns (xem
        // SourceContentUpserter.upsertPage() javadoc) -- backfill PHẢI khớp
        // đúng URL đã cấu hình cho source, không phải "trang xếp đầu danh
        // sách". Dựa vào vị trí chỉ tình cờ đúng ở SINGLE_PAGE (nơi seed luôn
        // là trang duy nhất); SITEMAP không hề đưa seed vào discovery.pages()
        // nên "trang đầu" của nó có thể là bất kỳ URL nào trong sitemap --
        // sai ngay cả khi KHÔNG đụng gì tới includePatterns.
        String seedUrl = UrlNormalizer.normalize(config.getUrl()).orElse(config.getUrl());
        Set<String> seenRefs = new LinkedHashSet<>();
        String firstPageError = null;

        for (WebCrawler.DiscoveredPage page : discovery.pages()) {
            try {
                byte[] html = page.html();
                if (html == null) {
                    SafeHttpFetcher.FetchResult result = fetcher.fetch(page.url());
                    if (!result.isHtml()) {
                        counters.skipped++;
                        continue;
                    }
                    html = result.getBody();
                }
                Document doc = Jsoup.parse(new String(html, StandardCharsets.UTF_8), page.url());
                // Giai đoạn B -- Markdown sạch, KHÔNG doc.body().text().
                String body = HtmlContentExtractor.toMarkdown(doc);
                if (body.isBlank()) {
                    counters.skipped++;
                    continue;
                }
                String title = !doc.title().isBlank() ? doc.title() : page.url();

                seenRefs.add(page.url());
                applyOutcome(counters,
                        upserter.upsertPage(tenantId, userId, source, page.url(), title, body,
                                page.url().equals(seedUrl)));
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                // 1 trang lỗi không làm hỏng cả run -- đếm rồi đi tiếp.
                log.info("Trang {} lỗi: {}", page.url(), e.getMessage());
                counters.failed++;
                // Giữ lỗi ĐẦU TIÊN để hiển thị cùng trạng thái PARTIAL. Không
                // có dòng này thì UI chỉ thấy "PARTIAL" trống trơn và người
                // dùng phải mò log server mới biết vì sao (phát hiện khi test
                // SSRF ở Giai đoạn D: 3 run PARTIAL mà lastError đều null).
                if (firstPageError == null) {
                    firstPageError = page.url() + " -> " + e.getMessage();
                }
            }

            if ((counters.created + counters.updated + counters.unchanged + counters.failed) % PROGRESS_FLUSH_EVERY == 0) {
                runService.saveProgress(runId, counters);
            }
        }

        counters.missing = upserter.handleMissingPages(tenantId, source.getId(), seenRefs, config.isPruneMissing());
        return firstPageError;
    }
}
