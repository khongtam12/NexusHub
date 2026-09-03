package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.GithubConnection;
import iuh.fit.knowledgeservice.repository.GithubConnectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- CRUD
 * cho {@link GithubConnection} + lấy installation access token còn hiệu lực
 * (D10). Token KHÔNG lưu DB -- cache trong bộ nhớ tiến trình, tự làm mới khi
 * gần hết hạn. Nhiều instance service không chia sẻ cache -- chấp nhận
 * được, mỗi instance tự gọi GitHub độc lập khi cần, rate limit App
 * (5000/giờ) đủ rộng rãi cho việc đó.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GithubConnectionService {

    /** Làm mới SỚM hơn hạn thật -- tránh 1 request đang chạy giữa chừng thì token hết hạn ngay sau khi lấy. */
    private static final Duration REFRESH_MARGIN = Duration.ofMinutes(5);

    private final GithubConnectionRepository connectionRepository;
    private final GithubApiClient apiClient;
    private final Map<String, GithubApiClient.InstallationToken> tokenCache = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public Optional<GithubConnection> getConnection(String tenantId) {
        return connectionRepository.findByTenantId(tenantId);
    }

    /**
     * D12 -- người bấm Connect SAU CÙNG thắng: nếu tenant đã có connection
     * (unique {@code tenant_id}), ghi đè thẳng, không chặn/queue, không báo
     * lỗi "đã kết nối rồi".
     *
     * <p>{@code connectedAt} set tường minh ở đây (không phải qua
     * {@code @PrePersist}) -- đây là mốc "lần kết nối GẦN NHẤT", phải đổi
     * cả khi ghi đè connection cũ (có thể đổi sang tài khoản GitHub khác),
     * không chỉ lần insert đầu tiên.
     */
    @Transactional
    public GithubConnection connect(String tenantId, String installationId, String githubAccountLogin,
            String connectedBy) {
        GithubConnection connection = connectionRepository.findByTenantId(tenantId)
                .orElseGet(() -> GithubConnection.builder().tenantId(tenantId).build());
        connection.setInstallationId(installationId);
        connection.setGithubAccountLogin(githubAccountLogin);
        connection.setConnectedBy(connectedBy);
        connection.setConnectedAt(LocalDateTime.now());
        return connectionRepository.save(connection);
    }

    /**
     * D9 -- xoá connection, KHÔNG đụng {@code KnowledgeSource} đang tham
     * chiếu {@code connectionId} trong config JSON. Lần sync kế tiếp của
     * source đó sẽ tự lỗi (không tìm thấy connection) và rơi vào nhánh
     * FAILED sẵn có của {@code SourceSyncRunner} -- đúng ý đồ, không cascade
     * xoá nội dung đã sync trước đó.
     */
    @Transactional
    public void disconnect(String tenantId) {
        connectionRepository.deleteByTenantId(tenantId);
        tokenCache.remove(tenantId);
    }

    /**
     * D10 -- trả installation access token còn hiệu lực, tự làm mới nếu cần.
     *
     * <p>LUÔN tra DB trước khi tin cache: nếu tenant vừa {@link #disconnect}
     * thì phải báo lỗi ngay, không được âm thầm trả 1 token cache cũ còn
     * hạn tới gần 1 giờ sau khi đã ngắt kết nối.
     *
     * @throws ResponseStatusException 409 nếu tenant chưa kết nối GitHub --
     *         đây là trạng thái BÌNH THƯỜNG (chưa bấm Connect, hoặc đã
     *         disconnect), không phải lỗi cấu hình/bug, nên KHÔNG dùng
     *         {@code IllegalStateException} (sẽ rơi thành 500 chung chung,
     *         frontend không phân biệt được với lỗi thật -- phát hiện lúc
     *         test tay bằng curl 2026-08-31).
     */
    public String getValidInstallationToken(String tenantId) throws IOException, InterruptedException {
        GithubConnection connection = connectionRepository.findByTenantId(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT,
                        "Tenant chưa kết nối GitHub -- bấm Connect trước"));

        GithubApiClient.InstallationToken cached = tokenCache.get(tenantId);
        if (cached != null && cached.expiresAt().isAfter(LocalDateTime.now().plus(REFRESH_MARGIN))) {
            return cached.token();
        }

        GithubApiClient.InstallationToken fresh = apiClient.createInstallationToken(connection.getInstallationId());
        tokenCache.put(tenantId, fresh);
        return fresh.token();
    }
}
