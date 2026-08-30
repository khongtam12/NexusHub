package iuh.fit.knowledgeservice.service.crawl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Giai đoạn D4 (knowledge-w1-master-execution-plan-v1.0.md, §4.2 v0.1) --
 * quyết định DANH SÁCH URL sẽ lấy nội dung, theo 3 chế độ. Không tự tải nội
 * dung trang về để lưu (việc đó do SourceSyncRunner làm qua cùng
 * {@link SafeHttpFetcher}); ở chế độ CRAWL nó có tải HTML để lần link, và
 * trả luôn phần HTML đã tải để không phải tải lần thứ hai.
 *
 * <p>Mọi request đi qua {@link SafeHttpFetcher} -- SSRF được validate ở từng
 * hop redirect, nhịp 1s/host và User-Agent tường minh nằm sẵn trong đó.
 * Crawler KHÔNG mở HttpClient riêng.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WebCrawler {

    private final SafeHttpFetcher fetcher;
    private final SitemapReader sitemapReader;

    /** 1 trang đã phát hiện. {@code html} != null nghĩa là đã tải sẵn (chế độ CRAWL). */
    public record DiscoveredPage(String url, byte[] html) {
    }

    public record DiscoveryResult(List<DiscoveredPage> pages, int skippedByRobots, int skippedByFilter) {
    }

    public DiscoveryResult discover(CrawlConfig config) {
        String seed = UrlNormalizer.normalize(config.getUrl()).orElse(config.getUrl());
        return switch (config.getMode()) {
            case SINGLE_PAGE -> new DiscoveryResult(List.of(new DiscoveredPage(seed, null)), 0, 0);
            case SITEMAP -> discoverFromSitemap(config, seed);
            case CRAWL -> crawlBfs(config, seed);
        };
    }

    private DiscoveryResult discoverFromSitemap(CrawlConfig config, String seed) {
        RobotsTxt robots = sitemapReader.fetchRobots(seed);
        List<String> urls = sitemapReader.collectUrls(seed, robots);

        Optional<String> seedHost = UrlNormalizer.hostOf(seed);
        List<DiscoveredPage> pages = new ArrayList<>();
        int skippedByRobots = 0;
        int skippedByFilter = 0;

        for (String url : urls) {
            if (pages.size() >= config.getMaxPages()) {
                break;
            }
            // Sitemap có thể liệt kê URL của host khác (hợp lệ theo chuẩn) --
            // vẫn giới hạn cùng host, đúng tinh thần "1 source = 1 site".
            if (seedHost.isPresent() && !seedHost.equals(UrlNormalizer.hostOf(url))) {
                skippedByFilter++;
                continue;
            }
            if (!UrlNormalizer.looksLikeHtmlUrl(url)
                    || !UrlNormalizer.matchesPatterns(url, config.getIncludePatterns(), config.getExcludePatterns())) {
                skippedByFilter++;
                continue;
            }
            if (!robots.isAllowed(url)) {
                skippedByRobots++;
                continue;
            }
            pages.add(new DiscoveredPage(url, null));
        }
        return new DiscoveryResult(pages, skippedByRobots, skippedByFilter);
    }

    private DiscoveryResult crawlBfs(CrawlConfig config, String seed) {
        RobotsTxt robots = sitemapReader.fetchRobots(seed);
        String seedHost = UrlNormalizer.hostOf(seed).orElse(null);

        List<DiscoveredPage> pages = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        Deque<Frontier> queue = new ArrayDeque<>();
        int skippedByRobots = 0;
        int skippedByFilter = 0;

        seen.add(seed);
        queue.add(new Frontier(seed, 0));

        while (!queue.isEmpty() && pages.size() < config.getMaxPages()) {
            Frontier current = queue.poll();

            if (!robots.isAllowed(current.url())) {
                skippedByRobots++;
                continue;
            }

            SafeHttpFetcher.FetchResult result;
            try {
                result = fetcher.fetch(current.url());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } catch (Exception e) {
                // 1 trang hỏng không làm hỏng cả run -- đếm là failed ở tầng
                // trên khi thực sự lấy nội dung; ở đây chỉ là không lần được
                // link tiếp từ nó.
                log.info("Bỏ qua {} khi lần link: {}", current.url(), e.getMessage());
                continue;
            }

            // Bỏ qua theo Content-Type khi URL không lộ đuôi (§4.2 v0.1).
            if (!result.isHtml()) {
                skippedByFilter++;
                continue;
            }

            pages.add(new DiscoveredPage(current.url(), result.getBody()));

            if (current.depth() >= config.getMaxDepth()) {
                continue;
            }
            Document doc = Jsoup.parse(new String(result.getBody(), StandardCharsets.UTF_8), current.url());
            for (var anchor : doc.select("a[href]")) {
                if (seen.size() > config.getMaxPages() * 10) {
                    break; // chặn frontier phình vô hạn trên site rất lớn
                }
                String absolute = anchor.attr("abs:href");
                Optional<String> normalized = UrlNormalizer.normalize(absolute);
                if (normalized.isEmpty()) {
                    continue;
                }
                String next = normalized.get();
                if (!seen.add(next)) {
                    continue;
                }
                if (seedHost != null && !seedHost.equals(UrlNormalizer.hostOf(next).orElse(null))) {
                    continue; // khác host -> ngoài phạm vi source này
                }
                if (!UrlNormalizer.looksLikeHtmlUrl(next)
                        || !UrlNormalizer.matchesPatterns(next, config.getIncludePatterns(), config.getExcludePatterns())) {
                    skippedByFilter++;
                    continue;
                }
                queue.add(new Frontier(next, current.depth() + 1));
            }
        }
        return new DiscoveryResult(pages, skippedByRobots, skippedByFilter);
    }

    private record Frontier(String url, int depth) {
    }
}
