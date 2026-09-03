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

@Slf4j
@Component
@RequiredArgsConstructor
public class GithubApiClient {

    private static final String API_BASE = "https://api.github.com";
    private static final Duration TIMEOUT = Duration.ofSeconds(20);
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

    public InstallationInfo getInstallation(String installationId) throws IOException, InterruptedException {
        HttpRequest request = appAuthenticatedRequest(API_BASE + "/app/installations/" + installationId)
                .GET()
                .build();
        JsonNode json = sendAndParse(request, "Không đọc được thông tin installation");
        return new InstallationInfo(json.path("account").path("login").asText());
    }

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
