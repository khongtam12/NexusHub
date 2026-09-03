package iuh.fit.knowledgeservice.service.crawl;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn D4 -- trần cứng an toàn (§4.2 v0.1): vượt thì 400, KHÔNG âm thầm
// cắt. Và tương thích ngược: nguồn tạo trước Giai đoạn D chỉ có {"url": ...}.
class CrawlConfigTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void legacyConfigWithOnlyUrlDefaultsToSinglePage() {
        // Đây là hình dạng config của MỌI nguồn tạo trước Giai đoạn D. Mặc
        // định phải là SINGLE_PAGE để không đổi hành vi của chúng.
        CrawlConfig config = CrawlConfig.parse(objectMapper, "{\"url\":\"https://a.com/x\"}");
        assertEquals(CrawlConfig.CrawlMode.SINGLE_PAGE, config.getMode());
        assertEquals("https://a.com/x", config.getUrl());
        assertFalse(config.isPruneMissing(), "pruneMissing phải mặc định TẮT");
    }

    @Test
    void parsesFullCrawlConfig() {
        String json = """
                {"url":"https://docs.a.com/","mode":"CRAWL","maxPages":80,"maxDepth":2,
                 "includePatterns":["/docs/"],"excludePatterns":["/blog/"],"pruneMissing":true}
                """;
        CrawlConfig config = CrawlConfig.parse(objectMapper, json);
        assertEquals(CrawlConfig.CrawlMode.CRAWL, config.getMode());
        assertEquals(80, config.getMaxPages());
        assertEquals(2, config.getMaxDepth());
        assertEquals(1, config.getIncludePatterns().size());
        assertEquals(1, config.getExcludePatterns().size());
        assertTrue(config.isPruneMissing());
    }

    @Test
    void maxPagesAboveHardCapIsRejectedNotSilentlyClamped() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> CrawlConfig.parse(objectMapper, "{\"url\":\"https://a.com\",\"maxPages\":500}"));
        assertTrue(e.getStatusCode().is4xxClientError());
        assertTrue(e.getReason() != null && e.getReason().contains("maxPages"), e.getReason());
    }

    @Test
    void maxDepthAboveHardCapIsRejected() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> CrawlConfig.parse(objectMapper, "{\"url\":\"https://a.com\",\"maxDepth\":9}"));
        assertTrue(e.getStatusCode().is4xxClientError());
        assertTrue(e.getReason() != null && e.getReason().contains("maxDepth"), e.getReason());
    }

    @Test
    void unknownModeIsRejectedWithClearMessage() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> CrawlConfig.parse(objectMapper, "{\"url\":\"https://a.com\",\"mode\":\"SPIDER\"}"));
        assertTrue(e.getReason() != null && e.getReason().contains("SPIDER"), e.getReason());
    }

    @Test
    void missingUrlAndInvalidJsonAreRejected() {
        assertThrows(ResponseStatusException.class, () -> CrawlConfig.parse(objectMapper, "{\"mode\":\"CRAWL\"}"));
        assertThrows(ResponseStatusException.class, () -> CrawlConfig.parse(objectMapper, "khong-phai-json"));
    }
}
