package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.GithubApiClient;
import iuh.fit.knowledgeservice.service.GithubConnectionService;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// Giai đoạn B5 P3 (knowledge-b5-github-oauth-connector-plan-v0.1.md, D4) --
// đúng URL/collaborator được gọi tuỳ connectionId có hay không. Đây là phần
// dễ lẫn lộn nhất của P3 (2 đường lấy content hoàn toàn khác nhau, không
// phải cùng URL thêm header), nên test tách bạch rõ 2 nhánh.
@ExtendWith(MockitoExtension.class)
class GithubConnectorSyncTest {

    @Mock
    private SourceSyncRunService runService;
    @Mock
    private SourceContentUpserter upserter;
    @Mock
    private SafeHttpFetcher fetcher;
    @Mock
    private GithubConnectionService connectionService;
    @Mock
    private GithubApiClient apiClient;

    private GithubConnector connector() {
        return new GithubConnector(runService, upserter, fetcher, connectionService, apiClient);
    }

    private static final String TREE_JSON = """
            {"truncated":false,"tree":[{"path":"a.md","type":"blob","sha":"sha-a"}]}
            """;

    @Test
    void publicRepo_usesFetcher_neverTouchesConnectionOrApiClient() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}")
                .build();
        when(fetcher.fetchBytes("https://api.github.com/repos/octocat/hello-world/git/trees/main?recursive=1"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "a.md", "sha-a")).thenReturn(false);
        when(fetcher.fetchBytes("https://raw.githubusercontent.com/octocat/hello-world/main/a.md"))
                .thenReturn("# Hello".getBytes(StandardCharsets.UTF_8));
        when(upserter.upsertPage(eq("t1"), eq("u1"), eq(source), eq("a.md"), eq("Hello"), eq("# Hello"), eq(false),
                eq("sha-a"))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source, counters);

        assertEquals(1, counters.created);
        verify(connectionService, never()).getValidInstallationToken(any());
        verify(apiClient, never()).fetchAuthenticated(any(), any(), any());
    }

    @Test
    void privateRepo_usesApiClientWithInstallationToken_neverTouchesFetcher() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"private-repo\",\"branch\":\"main\",\"connectionId\":\"conn-1\"}")
                .build();
        when(connectionService.getValidInstallationToken("t1")).thenReturn("tok-abc");
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/git/trees/main?recursive=1",
                "tok-abc", "application/vnd.github+json"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "a.md", "sha-a")).thenReturn(false);
        // Bẫy chính của P3: nội dung repo riêng tư đi qua Contents API
        // (?ref=branch), KHÔNG PHẢI raw.githubusercontent.com như repo
        // công khai -- URL này khác hẳn URL trong test ở trên.
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/a.md?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn("# Hello".getBytes(StandardCharsets.UTF_8));
        when(upserter.upsertPage(eq("t1"), eq("u1"), eq(source), eq("a.md"), eq("Hello"), eq("# Hello"), eq(false),
                eq("sha-a"))).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source, counters);

        assertEquals(1, counters.created);
        verify(fetcher, never()).fetchBytes(any());
    }

    // D4 -- mất kết nối GitHub (đã disconnect) là lỗi CẤP NGUỒN, phải ném ra
    // ngoài để cả run FAILED ngay, không lết qua từng file rồi mới báo.
    @Test
    void privateRepo_whenNotConnected_wholeRunFailsImmediately() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"private-repo\",\"branch\":\"main\",\"connectionId\":\"conn-1\"}")
                .build();
        when(connectionService.getValidInstallationToken("t1"))
                .thenThrow(new ResponseStatusException(HttpStatus.CONFLICT, "chưa kết nối"));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        assertThrows(ResponseStatusException.class,
                () -> connector().sync("run-1", "t1", "u1", source, counters));
    }

    // Giai đoạn B7 (knowledge-b7-github-limits-and-progress-plan-v0.1.md, D5)
    // -- vượt trần phải chặn TRƯỚC vòng lặp tải, không tải file nào cả (đúng
    // tinh thần "trần cứng, không âm thầm chạy dở dang rồi dừng giữa chừng").
    @Test
    void exceedingMaxFiles_throwsBeforeFetchingAnyFile() throws Exception {
        String twoFileTree = """
                {"truncated":false,"tree":[
                  {"path":"a.md","type":"blob","sha":"sha-a"},
                  {"path":"b.md","type":"blob","sha":"sha-b"}
                ]}
                """;
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\",\"maxFiles\":1}")
                .build();
        when(fetcher.fetchBytes("https://api.github.com/repos/octocat/hello-world/git/trees/main?recursive=1"))
                .thenReturn(twoFileTree.getBytes(StandardCharsets.UTF_8));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        IllegalStateException e = assertThrows(IllegalStateException.class,
                () -> connector().sync("run-1", "t1", "u1", source, counters));

        assertTrue(e.getMessage().contains("maxFiles") || e.getMessage().contains("2"), e.getMessage());
        verify(upserter, never()).upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any());
        verify(fetcher, never()).fetchBytes(
                "https://raw.githubusercontent.com/octocat/hello-world/main/a.md");
    }
}
