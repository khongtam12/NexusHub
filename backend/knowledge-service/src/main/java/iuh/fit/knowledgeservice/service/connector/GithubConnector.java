package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.GithubApiClient;
import iuh.fit.knowledgeservice.service.GithubConnectionService;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.UrlNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Giai đoạn B4 (knowledge-b4-github-connector-plan-v0.1.md) -- connector cho
 * repo GitHub CÔNG KHAI (D1: không nhận token).
 *
 * <p>Giai đoạn B5 P3 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D4)
 * -- mở rộng đọc thêm repo RIÊNG TƯ khi {@code GithubConfig.connectionId} có
 * giá trị: tra installation access token qua {@link GithubConnectionService}
 * rồi gọi GitHub qua {@link GithubApiClient} (có xác thực) thay vì
 * {@link SafeHttpFetcher} (không xác thực, chỉ đọc được repo công khai).
 * Toàn bộ logic discovery/upsert/prune KHÔNG đổi -- chỉ khác Ở ĐÂU lấy
 * bytes.
 *
 * <p>Liệt kê bằng Git Trees API (1 request cho cả repo, D3 của B4), dùng
 * blob SHA có sẵn để bỏ qua file không đổi TRƯỚC KHI tải (D5 của B4).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GithubConnector implements SourceConnector {

    private static final int PROGRESS_FLUSH_EVERY = 5;
    private static final Pattern MARKDOWN_H1 = Pattern.compile("^#\\s+(.+)$", Pattern.MULTILINE);

    private final SourceSyncRunService runService;
    private final SourceContentUpserter upserter;
    private final SafeHttpFetcher fetcher;
    private final GithubConnectionService connectionService;
    private final GithubApiClient apiClient;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.GITHUB;
    }

    @Override
    public String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        GithubConfig config = GithubConfig.parse(objectMapper, source.getConfig());
        // null = repo công khai (B4, không đổi); có giá trị = repo riêng tư
        // (B5) -- getValidInstallationToken tự ném ResponseStatusException
        // 409 nếu connection đã bị disconnect, đúng ý muốn: cả run FAILED
        // ngay, không lết qua từng file rồi mới báo (xem javadoc interface
        // SourceConnector.sync -- lỗi CẤP NGUỒN phải ném ra ngoài).
        String accessToken = config.isAuthenticated() ? connectionService.getValidInstallationToken(tenantId) : null;

        String treeUrl = "https://api.github.com/repos/" + config.getOwner() + "/" + config.getRepo()
                + "/git/trees/" + config.getBranch() + "?recursive=1";
        byte[] treeBytes = accessToken != null
                ? apiClient.fetchAuthenticated(treeUrl, accessToken, "application/vnd.github+json")
                : fetcher.fetchBytes(treeUrl);
        JsonNode root = objectMapper.readTree(treeBytes);

        // D3 (B4) -- trần cứng, không âm thầm sync thiếu: repo quá lớn để
        // Trees API liệt kê hết trong 1 request phải NÉM LỖI (cả run
        // FAILED), đúng tinh thần MAX_ALLOWED_PAGES của CrawlConfig.
        if (root.path("truncated").asBoolean(false)) {
            throw new IllegalStateException(
                    "Repo quá lớn, GitHub Trees API trả về không đủ (truncated=true) -- thu hẹp includePatterns"
                            + " hoặc chọn branch/thư mục con nhỏ hơn");
        }

        // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md,
        // D1/D5) -- lọc pattern TRƯỚC, đếm xong mới quyết định có chạy tiếp
        // hay không. Trần dựa trên số file ĐÃ KHỚP pattern (file không khớp
        // không bao giờ tính) -- kiểm TRƯỚC vòng lặp tải, không chạy dở dang
        // rồi dừng giữa chừng khi vượt trần.
        List<JsonNode> matchedFiles = new ArrayList<>();
        for (JsonNode entry : root.path("tree")) {
            if (!"blob".equals(entry.path("type").asText())) {
                continue;
            }
            String path = entry.path("path").asText();
            if (UrlNormalizer.matchesPatterns(path, config.getIncludePatterns(), config.getExcludePatterns())) {
                matchedFiles.add(entry);
            }
        }

        int maxFiles = config.effectiveMaxFiles();
        if (matchedFiles.size() > maxFiles) {
            throw new IllegalStateException(
                    matchedFiles.size() + " file khớp includePatterns, vượt trần " + maxFiles
                            + " -- thu hẹp includePatterns hoặc đặt maxFiles nhỏ hơn");
        }

        Set<String> seenRefs = new LinkedHashSet<>();
        String firstFileError = null;
        int processed = 0;

        for (JsonNode entry : matchedFiles) {
            String path = entry.path("path").asText();
            counters.found++;
            // File còn khớp pattern trong tree lần này -- tính là "còn thấy"
            // ngay cả khi nhánh dưới bỏ qua việc tải (unchanged) hoặc lỗi,
            // để handleMissingPages() không hiểu nhầm là đã bị xoá khỏi repo.
            seenRefs.add(path);
            String blobSha = entry.path("sha").asText();

            try {
                // D5 (B4) -- bỏ qua HẲN việc tải nếu blob SHA không đổi so
                // với lần sync trước. Đây là lợi ích chính của connector API
                // so với crawl.
                if (upserter.isUnchanged(tenantId, source.getId(), path, blobSha)) {
                    counters.unchanged++;
                } else {
                    String body = fetchContent(config, path, accessToken);
                    String title = extractTitle(body, path);
                    applyOutcome(counters,
                            upserter.upsertPage(tenantId, userId, source, path, title, body, false, blobSha));
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                // 1 file lỗi (vd. rate limit 403 giữa chừng) không làm sập
                // cả run -- đếm rồi đi tiếp, đúng bất biến của
                // WebsiteCrawlConnector.
                log.info("File {} lỗi: {}", path, e.getMessage());
                counters.failed++;
                if (firstFileError == null) {
                    firstFileError = path + " -> " + e.getMessage();
                }
            }

            processed++;
            if (processed % PROGRESS_FLUSH_EVERY == 0) {
                runService.saveProgress(runId, counters);
            }
        }

        counters.missing = upserter.handleMissingPages(tenantId, source.getId(), seenRefs, config.isPruneMissing());
        return firstFileError;
    }

    /**
     * B5 P3 -- 2 đường lấy nội dung file HOÀN TOÀN KHÁC NHAU, không phải
     * cùng URL thêm header:
     * <ul>
     *   <li>Repo công khai: {@code raw.githubusercontent.com} -- KHÔNG tốn
     *       rate limit của {@code api.github.com} (D7 của B4).</li>
     *   <li>Repo riêng tư: {@code raw.githubusercontent.com} không phục vụ
     *       ổn định nội dung riêng tư qua Bearer token -- phải dùng Contents
     *       API ({@code api.github.com/.../contents/...}) với
     *       {@code Accept: application/vnd.github.raw+json} để nhận bytes
     *       thô thay vì JSON+base64.</li>
     * </ul>
     */
    private String fetchContent(GithubConfig config, String path, String accessToken) throws Exception {
        if (accessToken != null) {
            String url = "https://api.github.com/repos/" + config.getOwner() + "/" + config.getRepo()
                    + "/contents/" + encodePath(path) + "?ref=" + config.getBranch();
            return new String(
                    apiClient.fetchAuthenticated(url, accessToken, "application/vnd.github.raw+json"),
                    StandardCharsets.UTF_8);
        }
        String url = "https://raw.githubusercontent.com/" + config.getOwner() + "/" + config.getRepo() + "/"
                + config.getBranch() + "/" + encodePath(path);
        return new String(fetcher.fetchBytes(url), StandardCharsets.UTF_8);
    }

    /**
     * Mỗi đoạn giữa các "/" tự encode riêng -- KHÔNG encode luôn dấu "/"
     * phân tách thư mục. Package-private + static -- để test gọi thẳng,
     * không cần dựng bean (cùng khuôn {@code PdfUploadConnector.extractPdfText}).
     */
    static String encodePath(String path) {
        String[] segments = path.split("/");
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                result.append('/');
            }
            result.append(URLEncoder.encode(segments[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return result.toString();
    }

    /**
     * D8 (B4) -- dòng "# " đầu tiên trong Markdown, không có thì lấy tên
     * file (bỏ đuôi mở rộng). Package-private + static, cùng lý do với
     * {@link #encodePath}.
     */
    static String extractTitle(String body, String path) {
        Matcher matcher = MARKDOWN_H1.matcher(body);
        if (matcher.find()) {
            String heading = matcher.group(1).strip();
            if (!heading.isBlank()) {
                return heading;
            }
        }
        String fileName = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
