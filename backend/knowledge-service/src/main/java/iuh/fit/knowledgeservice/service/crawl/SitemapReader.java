package iuh.fit.knowledgeservice.service.crawl;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.parser.Parser;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Giai đoạn D3 (knowledge-w1-master-execution-plan-v1.0.md, §4.2 v0.1) --
 * chế độ SITEMAP: robots.txt -> dòng {@code Sitemap:} -> fallback
 * {@code /sitemap.xml}. Parse {@code <loc>}, đệ quy vào sitemap index tối đa
 * 3 cấp.
 *
 * <p>Dùng Jsoup ở chế độ XML parser -- không thêm thư viện mới (quyết định
 * #5 §3 v0.1). Jsoup đã có sẵn cho việc trích HTML.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SitemapReader {

    private static final int MAX_SITEMAP_DEPTH = 3;

    private final SafeHttpFetcher fetcher;

    /**
     * Lấy robots.txt của host chứa {@code seedUrl}. Không tải được (404, lỗi
     * mạng, host chặn) -> trả về bản "không cấm gì": không có robots.txt là
     * trạng thái hợp lệ và phổ biến, không phải lỗi.
     */
    public RobotsTxt fetchRobots(String seedUrl) {
        try {
            URI uri = new URI(seedUrl);
            String robotsUrl = new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), "/robots.txt", null, null)
                    .toString();
            return RobotsTxt.parse(fetcher.fetchBytes(robotsUrl));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return RobotsTxt.permissive();
        } catch (Exception e) {
            log.info("Không đọc được robots.txt cho {} ({}) -- coi như không cấm gì", seedUrl, e.getMessage());
            return RobotsTxt.permissive();
        }
    }

    /**
     * Danh sách URL trang lấy từ sitemap. Thứ tự giữ nguyên theo thứ tự gặp,
     * trùng lặp bị loại (LinkedHashSet).
     */
    public List<String> collectUrls(String seedUrl, RobotsTxt robots) {
        Set<String> collected = new LinkedHashSet<>();
        Set<String> visitedSitemaps = new LinkedHashSet<>();

        List<String> entryPoints = new ArrayList<>(robots.getSitemaps());
        if (entryPoints.isEmpty()) {
            defaultSitemapUrl(seedUrl).ifPresent(entryPoints::add);
        }

        for (String sitemapUrl : entryPoints) {
            readSitemapRecursive(sitemapUrl, 1, collected, visitedSitemaps);
        }
        return new ArrayList<>(collected);
    }

    private java.util.Optional<String> defaultSitemapUrl(String seedUrl) {
        try {
            URI uri = new URI(seedUrl);
            return java.util.Optional.of(
                    new URI(uri.getScheme(), null, uri.getHost(), uri.getPort(), "/sitemap.xml", null, null).toString());
        } catch (Exception e) {
            return java.util.Optional.empty();
        }
    }

    private void readSitemapRecursive(String sitemapUrl, int depth, Set<String> collected, Set<String> visited) {
        if (depth > MAX_SITEMAP_DEPTH || !visited.add(sitemapUrl)) {
            return;
        }
        byte[] raw;
        try {
            raw = fetcher.fetchBytes(sitemapUrl);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (Exception e) {
            log.info("Không đọc được sitemap {} ({})", sitemapUrl, e.getMessage());
            return;
        }

        var doc = Jsoup.parse(new String(raw, StandardCharsets.UTF_8), sitemapUrl, Parser.xmlParser());

        // <sitemapindex> chứa <sitemap><loc>, khác <urlset> chứa <url><loc>.
        // Phân biệt bằng thẻ CHA của <loc> -- cùng tên thẻ <loc> ở cả 2 loại.
        boolean isIndex = !doc.select("sitemapindex").isEmpty();
        for (var loc : doc.select("loc")) {
            String value = loc.text().trim();
            if (value.isEmpty()) {
                continue;
            }
            boolean parentIsSitemapEntry = loc.parent() != null && "sitemap".equals(loc.parent().tagName());
            if (isIndex || parentIsSitemapEntry) {
                readSitemapRecursive(value, depth + 1, collected, visited);
            } else {
                UrlNormalizer.normalize(value).ifPresent(collected::add);
            }
        }
    }
}
