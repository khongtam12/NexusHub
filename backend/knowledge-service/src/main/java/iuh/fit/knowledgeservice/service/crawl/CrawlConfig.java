package iuh.fit.knowledgeservice.service.crawl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Builder;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Giai đoạn D (§4.2 v0.1) -- đọc {@code KnowledgeSource.config} (JSON) thành
 * tham số crawl. Giữ config ở dạng JSON gộp thay vì chi tiết hoá thành cột
 * riêng, đúng quyết định đã chốt ở {@code knowledge-schema-v0.1.md §4.1}.
 *
 * <p>Nguồn tạo trước Giai đoạn D chỉ có {@code {"url": "..."}} -- không có
 * {@code mode}. Mặc định {@link CrawlMode#SINGLE_PAGE} giữ nguyên hành vi
 * v1 cho các nguồn đó, đúng yêu cầu "giữ nguyên để không phá nguồn đã tạo".
 */
@Getter
@Builder
public class CrawlConfig {

    /** Trần cứng an toàn (§4.2 v0.1) -- vượt thì 400, KHÔNG âm thầm cắt. */
    public static final int MAX_ALLOWED_PAGES = 200;
    public static final int MAX_ALLOWED_DEPTH = 5;

    private static final int DEFAULT_MAX_PAGES = 50;
    private static final int DEFAULT_MAX_DEPTH = 3;

    public enum CrawlMode {
        SINGLE_PAGE,
        SITEMAP,
        CRAWL
    }

    private final String url;
    private final CrawlMode mode;
    private final int maxPages;
    private final int maxDepth;
    private final List<String> includePatterns;
    private final List<String> excludePatterns;
    private final boolean pruneMissing;

    public static CrawlConfig parse(ObjectMapper objectMapper, String configJson) {
        JsonNode node;
        try {
            node = objectMapper.readTree(configJson);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config không phải JSON hợp lệ");
        }

        String url = text(node, "url");
        if (url == null || url.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config thiếu field \"url\"");
        }

        CrawlMode mode = CrawlMode.SINGLE_PAGE;
        String rawMode = text(node, "mode");
        if (rawMode != null && !rawMode.isBlank()) {
            try {
                mode = CrawlMode.valueOf(rawMode.trim().toUpperCase(java.util.Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "mode không hợp lệ: \"" + rawMode + "\" (chỉ SINGLE_PAGE | SITEMAP | CRAWL)");
            }
        }

        int maxPages = intOrDefault(node, "maxPages", DEFAULT_MAX_PAGES);
        int maxDepth = intOrDefault(node, "maxDepth", DEFAULT_MAX_DEPTH);
        if (maxPages < 1 || maxPages > MAX_ALLOWED_PAGES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "maxPages phải trong khoảng 1.." + MAX_ALLOWED_PAGES + " (nhận được: " + maxPages + ")");
        }
        if (maxDepth < 0 || maxDepth > MAX_ALLOWED_DEPTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "maxDepth phải trong khoảng 0.." + MAX_ALLOWED_DEPTH + " (nhận được: " + maxDepth + ")");
        }

        return CrawlConfig.builder()
                .url(url)
                .mode(mode)
                .maxPages(maxPages)
                .maxDepth(maxDepth)
                .includePatterns(stringList(node, "includePatterns"))
                .excludePatterns(stringList(node, "excludePatterns"))
                .pruneMissing(node.path("pruneMissing").asBoolean(false))
                .build();
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    private static int intOrDefault(JsonNode node, String field, int fallback) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? fallback : value.asInt(fallback);
    }

    private static List<String> stringList(JsonNode node, String field) {
        List<String> result = new ArrayList<>();
        JsonNode array = node.path(field);
        if (array.isArray()) {
            array.forEach(item -> {
                String value = item.asText("");
                if (!value.isBlank()) {
                    result.add(value);
                }
            });
        }
        return result;
    }
}
