package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Builder;
import lombok.Getter;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/**
 * Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md §2) -- đọc
 * {@code KnowledgeSource.config} (JSON) thành tham số cho
 * {@link GithubConnector}. Cùng khuôn {@code CrawlConfig} của Website: parse
 * tĩnh, validate ngay khi parse thay vì rải rác trong lúc sync.
 */
@Getter
@Builder
public class GithubConfig {

    private static final List<String> DEFAULT_INCLUDE_PATTERNS = List.of(".md", ".mdx");

    // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D2)
    // -- tái dùng ĐÚNG con số của CrawlConfig.MAX_ALLOWED_PAGES (Website),
    // không tự bịa số riêng cho GitHub. Bảo vệ 2 luồng async dùng chung
    // (AsyncConfig.corePoolSize=2) khỏi bị 1 repo cực lớn chiếm quá lâu.
    public static final int MAX_ALLOWED_FILES = 200;

    private final String owner;
    private final String repo;
    private final String branch;
    private final List<String> includePatterns;
    private final List<String> excludePatterns;
    private final boolean pruneMissing;
    // Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D4) --
    // null/rỗng = repo công khai, luồng B4 KHÔNG đổi (SafeHttpFetcher, không
    // auth). Có giá trị = tra token qua GithubConnectionService, đọc được cả
    // repo riêng tư -- xem GithubConnector.sync().
    private final String connectionId;
    // Giai đoạn B7 (D3) -- null = dùng thẳng MAX_ALLOWED_FILES làm trần
    // (khác CrawlConfig.maxPages luôn có DEFAULT nhỏ hơn trần -- ở đây không
    // cần 1 default riêng nhỏ hơn, người dùng muốn thu hẹp thì tự đặt).
    private final Integer maxFiles;

    public static GithubConfig parse(ObjectMapper objectMapper, String configJson) {
        JsonNode node;
        try {
            node = objectMapper.readTree(configJson);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config không phải JSON hợp lệ");
        }

        String owner = text(node, "owner");
        String repo = text(node, "repo");
        String branch = text(node, "branch");
        if (owner == null || owner.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config thiếu field \"owner\"");
        }
        if (repo == null || repo.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config thiếu field \"repo\"");
        }
        if (branch == null || branch.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "config thiếu field \"branch\"");
        }

        List<String> includePatterns = stringList(node, "includePatterns");
        String connectionId = text(node, "connectionId");

        Integer maxFiles = null;
        JsonNode maxFilesNode = node.path("maxFiles");
        if (!maxFilesNode.isMissingNode() && !maxFilesNode.isNull()) {
            maxFiles = maxFilesNode.asInt();
            if (maxFiles < 1 || maxFiles > MAX_ALLOWED_FILES) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "maxFiles phải trong khoảng 1.." + MAX_ALLOWED_FILES + " (nhận được: " + maxFiles + ")");
            }
        }

        return GithubConfig.builder()
                .owner(owner)
                .repo(repo)
                .branch(branch)
                .includePatterns(includePatterns.isEmpty() ? DEFAULT_INCLUDE_PATTERNS : includePatterns)
                .excludePatterns(stringList(node, "excludePatterns"))
                .pruneMissing(node.path("pruneMissing").asBoolean(false))
                .connectionId(connectionId == null || connectionId.isBlank() ? null : connectionId)
                .maxFiles(maxFiles)
                .build();
    }

    /** true nếu source này dùng repo riêng tư qua "Connect GitHub account" (B5), false = repo công khai (B4). */
    public boolean isAuthenticated() {
        return connectionId != null;
    }

    /** D3 -- {@code maxFiles} nếu người dùng tự đặt, không thì dùng thẳng trần cứng. */
    public int effectiveMaxFiles() {
        return maxFiles != null ? maxFiles : MAX_ALLOWED_FILES;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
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
