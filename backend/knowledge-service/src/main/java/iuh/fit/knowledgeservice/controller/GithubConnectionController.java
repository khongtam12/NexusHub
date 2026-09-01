package iuh.fit.knowledgeservice.controller;

import iuh.fit.knowledgeservice.dto.request.GithubCallbackRequest;
import iuh.fit.knowledgeservice.dto.response.GithubConnectUrlResponse;
import iuh.fit.knowledgeservice.dto.response.GithubConnectionResponse;
import iuh.fit.knowledgeservice.dto.response.GithubRepoResponse;
import iuh.fit.knowledgeservice.model.GithubConnection;
import iuh.fit.knowledgeservice.service.GithubApiClient;
import iuh.fit.knowledgeservice.service.GithubConnectionService;
import iuh.fit.knowledgeservice.service.GithubOAuthStateService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

/**
 * Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- luồng
 * "Connect GitHub account" (đọc được repo riêng tư), song song với connector
 * "public repo, dán tay owner/repo" đã có ở B4 (không đổi, không đụng ở
 * đây).
 *
 * <p>Callback KHÔNG phải GitHub gọi thẳng vào đây -- GitHub redirect trình
 * duyệt người dùng sang 1 trang FRONTEND cố định (đã cấu hình sẵn trong
 * GitHub App settings), trang đó tự POST lại backend qua apiClient đã xác
 * thực (đã có {@code X-Tenant-Id}/{@code X-User-Id} từ session đang đăng
 * nhập). {@code state} vẫn bắt buộc xác minh (xem
 * {@link GithubOAuthStateService}) để chống 1 link giả mạo gắn nhầm
 * installation_id của kẻ tấn công vào tenant nạn nhân.
 */
@RestController
@RequestMapping("/api/v1/knowledge/github")
public class GithubConnectionController {

    private final GithubConnectionService connectionService;
    private final GithubOAuthStateService stateService;
    private final GithubApiClient apiClient;

    // @Value không dùng field injection ở đây (khác các service khác trong
    // module) vì controller không cần test bằng cách set field trực tiếp
    // như GithubAppAuth/GithubOAuthStateService -- constructor injection
    // bình thường là đủ.
    private final String appSlug;

    public GithubConnectionController(GithubConnectionService connectionService,
            GithubOAuthStateService stateService, GithubApiClient apiClient,
            @Value("${app.github.app-slug:}") String appSlug) {
        this.connectionService = connectionService;
        this.stateService = stateService;
        this.apiClient = apiClient;
        this.appSlug = appSlug;
    }

    @GetMapping("/connect")
    public ResponseEntity<GithubConnectUrlResponse> connect(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestHeader("X-User-Id") String userId) {
        if (appSlug == null || appSlug.isBlank()) {
            throw new IllegalStateException("GITHUB_APP_SLUG chưa cấu hình -- P0 (đăng ký GitHub App) chưa xong");
        }
        String state = stateService.issue(tenantId, userId);
        String encodedState = URLEncoder.encode(state, StandardCharsets.UTF_8);
        String installUrl = "https://github.com/apps/" + appSlug + "/installations/new?state=" + encodedState;
        return ResponseEntity.ok(GithubConnectUrlResponse.builder().installUrl(installUrl).build());
    }

    @PostMapping("/callback")
    public ResponseEntity<GithubConnectionResponse> callback(@RequestHeader("X-Tenant-Id") String tenantId,
            @RequestBody GithubCallbackRequest request) throws Exception {
        GithubOAuthStateService.StatePayload payload = stateService.verify(request.getState());
        // D7 -- state phải khớp ĐÚNG tenant của session đang gọi, không chỉ
        // chữ ký hợp lệ. Session khác tenant cầm 1 state hợp lệ (của người
        // khác, hoặc do lỗi client) không được phép hoàn tất kết nối hộ.
        if (!payload.tenantId().equals(tenantId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "state không khớp tenant hiện tại");
        }

        String installationId = request.getInstallationId();
        if (installationId == null || installationId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Thiếu installation_id");
        }

        GithubApiClient.InstallationInfo installation = apiClient.getInstallation(installationId);
        GithubConnection connection = connectionService.connect(
                tenantId, installationId, installation.accountLogin(), payload.userId());

        return ResponseEntity.ok(toResponse(connection));
    }

    @GetMapping("/connection")
    public ResponseEntity<GithubConnectionResponse> getConnection(@RequestHeader("X-Tenant-Id") String tenantId) {
        Optional<GithubConnection> connection = connectionService.getConnection(tenantId);
        return ResponseEntity.ok(connection.map(this::toResponse)
                .orElseGet(() -> GithubConnectionResponse.builder().connected(false).build()));
    }

    @DeleteMapping("/connection")
    public ResponseEntity<Void> disconnect(@RequestHeader("X-Tenant-Id") String tenantId) {
        connectionService.disconnect(tenantId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/repos")
    public ResponseEntity<List<GithubRepoResponse>> listRepos(@RequestHeader("X-Tenant-Id") String tenantId)
            throws Exception {
        String token = connectionService.getValidInstallationToken(tenantId);
        List<GithubRepoResponse> repos = apiClient.listInstallationRepositories(token).stream()
                .map(r -> GithubRepoResponse.builder()
                        .owner(r.owner())
                        .name(r.name())
                        .defaultBranch(r.defaultBranch())
                        .privateRepo(r.privateRepo())
                        .build())
                .toList();
        return ResponseEntity.ok(repos);
    }

    private GithubConnectionResponse toResponse(GithubConnection connection) {
        return GithubConnectionResponse.builder()
                .connected(true)
                .connectionId(connection.getId())
                .githubAccountLogin(connection.getGithubAccountLogin())
                .connectedBy(connection.getConnectedBy())
                .connectedAt(connection.getConnectedAt())
                .build();
    }
}
