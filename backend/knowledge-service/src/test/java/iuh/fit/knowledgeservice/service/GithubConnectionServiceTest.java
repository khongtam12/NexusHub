package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.GithubConnection;
import iuh.fit.knowledgeservice.repository.GithubConnectionRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Giai đoạn B5 (knowledge-b5-github-oauth-connector-plan-v0.1.md) -- CRUD +
// cache token, mock repository/apiClient, KHÔNG cần Postgres, KHÔNG gọi
// GitHub thật (getValidInstallationToken riêng ở dưới, các test CRUD khác
// không đụng apiClient nên không cần stub gì thêm cho nó).
@ExtendWith(MockitoExtension.class)
class GithubConnectionServiceTest {

    @Mock
    private GithubConnectionRepository connectionRepository;

    @Mock
    private GithubApiClient apiClient;

    private GithubConnectionService service() {
        return new GithubConnectionService(connectionRepository, apiClient);
    }

    @Test
    void connect_whenNoExistingConnection_createsNewRow() {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.empty());
        when(connectionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GithubConnection result = service.connect("t1", "inst-1", "acme-corp", "user-1");

        assertEquals("t1", result.getTenantId());
        assertEquals("inst-1", result.getInstallationId());
        assertEquals("acme-corp", result.getGithubAccountLogin());
        assertEquals("user-1", result.getConnectedBy());
    }

    // D12 -- người bấm Connect SAU CÙNG thắng, ghi đè thẳng, không tạo row thứ 2.
    @Test
    void connect_whenAlreadyConnected_overwritesExistingRow() {
        GithubConnectionService service = service();
        GithubConnection existing = GithubConnection.builder()
                .id("conn-1").tenantId("t1")
                .installationId("old-inst").githubAccountLogin("old-org")
                .connectedBy("user-old").connectedAt(LocalDateTime.now().minusDays(10))
                .build();
        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(connectionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GithubConnection result = service.connect("t1", "new-inst", "new-org", "user-new");

        assertEquals("conn-1", result.getId(), "phải là CÙNG row (ghi đè), không tạo row mới");
        assertEquals("new-inst", result.getInstallationId());
        assertEquals("new-org", result.getGithubAccountLogin());
        assertEquals("user-new", result.getConnectedBy());
        verify(connectionRepository, times(1)).save(any());
    }

    // connectedAt phải đổi cả khi GHI ĐÈ (không chỉ lần tạo đầu) -- đây là
    // mốc "lần kết nối GẦN NHẤT", đổi vì có thể sang tài khoản GitHub khác.
    @Test
    void connect_whenOverwriting_updatesConnectedAtToNow() {
        GithubConnectionService service = service();
        LocalDateTime oldConnectedAt = LocalDateTime.now().minusDays(10);
        GithubConnection existing = GithubConnection.builder()
                .id("conn-1").tenantId("t1")
                .installationId("old-inst").githubAccountLogin("old-org")
                .connectedBy("user-old").connectedAt(oldConnectedAt)
                .build();
        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.of(existing));
        when(connectionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        GithubConnection result = service.connect("t1", "new-inst", "new-org", "user-new");

        assertTrue(result.getConnectedAt().isAfter(oldConnectedAt));
    }

    @Test
    void getConnection_delegatesToRepository() {
        GithubConnectionService service = service();
        GithubConnection stored = GithubConnection.builder().tenantId("t1").installationId("inst-1").build();
        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.of(stored));

        Optional<GithubConnection> result = service.getConnection("t1");

        assertEquals("inst-1", result.orElseThrow().getInstallationId());
    }

    // D9 -- disconnect KHÔNG được đụng gì tới KnowledgeSource/content khác,
    // chỉ xoá đúng row connection. Ở tầng service không có gì để verify thêm
    // ngoài việc đúng repository method được gọi, đúng tenantId.
    @Test
    void disconnect_deletesRowByTenantId_touchesNothingElse() {
        GithubConnectionService service = service();

        service.disconnect("t1");

        verify(connectionRepository, times(1)).deleteByTenantId("t1");
        verify(connectionRepository, never()).delete(any());
        verify(connectionRepository, never()).deleteAll();
    }

    // D10 -- các ca cho getValidInstallationToken.

    @Test
    void getValidInstallationToken_whenNotConnected_throws409NotGeneric500() {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.empty());

        // "Chưa kết nối" là trạng thái bình thường, không phải bug -- phải
        // là ResponseStatusException (409) để frontend phân biệt được với
        // lỗi thật, KHÔNG phải IllegalStateException rơi thành 500 chung
        // chung (bẫy phát hiện lúc test tay bằng curl 2026-08-31).
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> service.getValidInstallationToken("t1"));
        assertEquals(409, e.getStatusCode().value());
    }

    @Test
    void getValidInstallationToken_firstCall_fetchesAndCaches() throws Exception {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(GithubConnection.builder().tenantId("t1").installationId("inst-1").build()));
        when(apiClient.createInstallationToken("inst-1")).thenReturn(
                new GithubApiClient.InstallationToken("tok-abc", LocalDateTime.now().plusHours(1)));

        String token = service.getValidInstallationToken("t1");

        assertEquals("tok-abc", token);
        verify(apiClient, times(1)).createInstallationToken("inst-1");
    }

    @Test
    void getValidInstallationToken_secondCall_reusesCacheWithoutCallingGithubAgain() throws Exception {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(GithubConnection.builder().tenantId("t1").installationId("inst-1").build()));
        when(apiClient.createInstallationToken("inst-1")).thenReturn(
                new GithubApiClient.InstallationToken("tok-abc", LocalDateTime.now().plusHours(1)));

        service.getValidInstallationToken("t1");
        service.getValidInstallationToken("t1");

        verify(apiClient, times(1)).createInstallationToken("inst-1");
    }

    // Token còn hạn nhưng gần hết (dưới 5 phút, D10) -- phải làm mới TRƯỚC,
    // không đợi hết hạn thật rồi mới gọi lại.
    @Test
    void getValidInstallationToken_nearExpiry_refreshesEarly() throws Exception {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(GithubConnection.builder().tenantId("t1").installationId("inst-1").build()));
        when(apiClient.createInstallationToken("inst-1"))
                .thenReturn(new GithubApiClient.InstallationToken("tok-1", LocalDateTime.now().plusMinutes(3)))
                .thenReturn(new GithubApiClient.InstallationToken("tok-2", LocalDateTime.now().plusHours(1)));

        String first = service.getValidInstallationToken("t1");
        String second = service.getValidInstallationToken("t1");

        assertEquals("tok-1", first);
        assertEquals("tok-2", second, "token gần hết hạn (3 phút) phải được làm mới, không tái dùng");
        verify(apiClient, times(2)).createInstallationToken("inst-1");
    }

    // Bẫy đã sửa lúc viết: cache KHÔNG được phép "sống sót" qua disconnect --
    // phải tra DB trước, không tin cache mù quáng.
    @Test
    void getValidInstallationToken_afterDisconnect_throwsEvenIfCacheStillLooksValid() throws Exception {
        GithubConnectionService service = service();
        when(connectionRepository.findByTenantId("t1"))
                .thenReturn(Optional.of(GithubConnection.builder().tenantId("t1").installationId("inst-1").build()));
        when(apiClient.createInstallationToken("inst-1")).thenReturn(
                new GithubApiClient.InstallationToken("tok-abc", LocalDateTime.now().plusHours(1)));
        service.getValidInstallationToken("t1");

        when(connectionRepository.findByTenantId("t1")).thenReturn(Optional.empty());
        service.disconnect("t1");

        assertThrows(ResponseStatusException.class, () -> service.getValidInstallationToken("t1"));
    }
}
