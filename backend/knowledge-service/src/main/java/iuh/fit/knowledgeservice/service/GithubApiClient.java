package iuh.fit.knowledgeservice.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D5 đã sửa)
 * -- HTTP client RIÊNG cho lời gọi GitHub App có xác thực. Cố ý KHÔNG dùng
 * {@link iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher}: class đó
 * lo cho URL BẤT KỲ người dùng gõ (SsrfGuard, robots.txt, throttle lịch sự
 * với site lạ); ở đây host luôn cố định (api.github.com), cần POST + header
 * Bearer, và GitHub tự giới hạn rate (5000/giờ) nên không cần tự áp throttle
 * thêm -- 2 mối lo khác hẳn nhau, không ép chung 1 class.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class GithubApiClient {

    private static final String API_BASE = "https://api.github.com";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
    /** Trần cứng an toàn cho phân trang danh sách repo -- không lặp vô hạn nếu GitHub trả dữ liệu bất thường. */
    private static final int MAX_REPO_PAGES = 20;

    private final GithubAppAuth appAuth;
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder().connectTimeout(TIMEOUT).build();

    public record InstallationToken(String token, LocalDateTime expiresAt) {
    }

    public record InstallationInfo(String accountLogin) {
    }

    public record RepoSummary(String owner, String name, String defaultBranch, boolean privateRepo) {
    }

    /** {@code POST /app/installations/{id}/access_tokens} -- xác thực bằng App JWT (không phải installation token). */
    public InstallationToken createInstallationToken(String installationId) throws IOException, InterruptedException {
        HttpRequest request = appAuthenticatedRequest(
                API_BASE + "/app/installations/" + installationId + "/access_tokens")
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        JsonNode json = sendAndParse(request, "Không tạo được installation access token");
        String token = json.path("token").asText();
        LocalDateTime expiresAt = OffsetDateTime.parse(json.path("expires_at").asText()).toLocalDateTime();
        return new InstallationToken(token, expiresAt);
    }

    /** {@code GET /app/installations/{id}} -- lấy tên tài khoản GitHub đã cài App, để hiển thị "Connected as X". */
    public InstallationInfo getInstallation(String installationId) throws IOException, InterruptedException {
        HttpRequest request = appAuthenticatedRequest(API_BASE + "/app/installations/" + installationId)
                .GET()
                .build();
        JsonNode json = sendAndParse(request, "Không đọc được thông tin installation");
        return new InstallationInfo(json.path("account").path("login").asText());
    }

    /** {@code GET /installation/repositories} -- đúng danh sách repo App ĐÃ được cấp quyền (D8), xác thực bằng installation token (không phải App JWT). */
    public List<RepoSummary> listInstallationRepositories(String installationToken) throws IOException, InterruptedException {
        List<RepoSummary> result = new ArrayList<>();
        for (int page = 1; page <= MAX_REPO_PAGES; page++) {
            HttpRequest request = HttpRequest.newBuilder(
                            URI.create(API_BASE + "/installation/repositories?per_page=100&page=" + page))
                    .header("Authorization", "Bearer " + installationToken)
                    .header("Accept", "application/vnd.github+json")
                    .timeout(TIMEOUT)
                    .GET()
                    .build();
            JsonNode json = sendAndParse(request, "Không lấy được danh sách repo");
            JsonNode repos = json.path("repositories");
            if (!repos.isArray() || repos.isEmpty()) {
                break;
            }
            for (JsonNode repo : repos) {
                result.add(new RepoSummary(
                        repo.path("owner").path("login").asText(),
                        repo.path("name").asText(),
                        repo.path("default_branch").asText("main"),
                        repo.path("private").asBoolean(false)));
            }
            if (repos.size() < 100) {
                break;
            }
        }
        return result;
    }

    /**
     * Giai đoạn B5 P3 -- GET bất kỳ URL GitHub nào bằng installation access
     * token (KHÔNG phải App JWT), trả về bytes thô. Dùng cho
     * {@code GithubConnector} khi source có {@code connectionId} (repo
     * riêng tư) -- thay cho {@code SafeHttpFetcher} không hỗ trợ header xác
     * thực.
     */
    public byte[] fetchAuthenticated(String url, String installationToken, String acceptHeader)
            throws IOException, InterruptedException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + installationToken)
                .header("Accept", acceptHeader)
                .timeout(TIMEOUT)
                .GET()
                .build();
        HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
        if (response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "GitHub API lỗi (HTTP " + response.statusCode() + "): " + url);
        }
        return response.body();
    }

    private HttpRequest.Builder appAuthenticatedRequest(String url) {
        return HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + appAuth.signAppJwt())
                .header("Accept", "application/vnd.github+json")
                .timeout(TIMEOUT);
    }

    private JsonNode sendAndParse(HttpRequest request, String errorContext) throws IOException, InterruptedException {
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() >= 300) {
            throw new IllegalStateException(errorContext + " (HTTP " + response.statusCode() + "): " + response.body());
        }
        return objectMapper.readTree(response.body());
    }
}
