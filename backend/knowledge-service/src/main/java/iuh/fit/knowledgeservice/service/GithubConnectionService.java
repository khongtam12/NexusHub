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

@Slf4j
@Service
@RequiredArgsConstructor
public class GithubConnectionService {

    private static final Duration REFRESH_MARGIN = Duration.ofMinutes(5);

    private final GithubConnectionRepository connectionRepository;
    private final GithubApiClient apiClient;
    private final Map<String, GithubApiClient.InstallationToken> tokenCache = new ConcurrentHashMap<>();

    @Transactional(readOnly = true)
    public Optional<GithubConnection> getConnection(String tenantId) {
        return connectionRepository.findByTenantId(tenantId);
    }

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

    @Transactional
    public void disconnect(String tenantId) {
        connectionRepository.deleteByTenantId(tenantId);
        tokenCache.remove(tenantId);
    }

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
