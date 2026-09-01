package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

// Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md §2) -- cùng khuôn
// CrawlConfigTest: validate field bắt buộc ngay khi parse, không rải rác
// trong lúc sync.
class GithubConfigTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void parsesFullConfig() {
        String json = """
                {"owner":"octocat","repo":"hello-world","branch":"main",
                 "includePatterns":[".md"],"excludePatterns":["/vendor/"],"pruneMissing":true}
                """;
        GithubConfig config = GithubConfig.parse(objectMapper, json);
        assertEquals("octocat", config.getOwner());
        assertEquals("hello-world", config.getRepo());
        assertEquals("main", config.getBranch());
        assertEquals(1, config.getIncludePatterns().size());
        assertEquals(1, config.getExcludePatterns().size());
        assertTrue(config.isPruneMissing());
    }

    @Test
    void includePatternsDefaultToMarkdownWhenOmitted() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}");
        assertEquals(2, config.getIncludePatterns().size());
        assertTrue(config.getIncludePatterns().contains(".md"));
        assertTrue(config.getIncludePatterns().contains(".mdx"));
        assertFalse(config.isPruneMissing(), "pruneMissing phải mặc định TẮT");
    }

    @Test
    void missingOwnerRepoOrBranchIsRejected() {
        assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper, "{\"repo\":\"hello-world\",\"branch\":\"main\"}"));
        assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper, "{\"owner\":\"octocat\",\"branch\":\"main\"}"));
        assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper, "{\"owner\":\"octocat\",\"repo\":\"hello-world\"}"));
    }

    @Test
    void invalidJsonIsRejected() {
        assertThrows(ResponseStatusException.class, () -> GithubConfig.parse(objectMapper, "khong-phai-json"));
    }

    // Giai đoạn B5 P3 (D4) -- connectionId thiếu/rỗng = repo công khai
    // (luồng B4 không đổi), có giá trị = repo riêng tư qua connection.
    @Test
    void connectionIdAbsent_isNotAuthenticated() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}");
        assertFalse(config.isAuthenticated());
        assertEquals(null, config.getConnectionId());
    }

    @Test
    void connectionIdBlank_treatedSameAsAbsent() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"connectionId\":\"  \"}");
        assertFalse(config.isAuthenticated());
    }

    @Test
    void connectionIdPresent_isAuthenticated() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"connectionId\":\"conn-1\"}");
        assertTrue(config.isAuthenticated());
        assertEquals("conn-1", config.getConnectionId());
    }

    // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D2/D3).

    @Test
    void maxFiles_absent_effectiveDefaultsToHardCeiling() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}");
        assertEquals(GithubConfig.MAX_ALLOWED_FILES, config.effectiveMaxFiles());
    }

    @Test
    void maxFiles_present_effectiveUsesUserValue() {
        GithubConfig config = GithubConfig.parse(objectMapper,
                "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"maxFiles\":50}");
        assertEquals(50, config.effectiveMaxFiles());
    }

    @Test
    void maxFiles_aboveHardCeiling_isRejectedNotSilentlyClamped() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper,
                        "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"maxFiles\":500}"));
        assertTrue(e.getStatusCode().is4xxClientError());
        assertTrue(e.getReason() != null && e.getReason().contains("maxFiles"), e.getReason());
    }

    @Test
    void maxFiles_zeroOrNegative_isRejected() {
        assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper,
                        "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"maxFiles\":0}"));
        assertThrows(ResponseStatusException.class,
                () -> GithubConfig.parse(objectMapper,
                        "{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"maxFiles\":-1}"));
    }
}
