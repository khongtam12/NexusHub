package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.GithubApiClient;
import iuh.fit.knowledgeservice.service.GithubConnectionService;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GithubConnectorImageTest {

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
    @Mock
    private MediaMirrorService mediaMirrorService;

    private GithubConnector connector() {
        return new GithubConnector(runService, upserter, fetcher, connectionService, apiClient, mediaMirrorService);
    }

    private static final String TREE_JSON = """
            {"truncated":false,"tree":[{"path":"docs/guide.md","type":"blob","sha":"sha-a"}]}
            """;
    private static final String BODY_WITH_IMAGE = "# Hướng dẫn\n\n![Bước 1](./img/step1.png)";

    @Test
    void publicRepo_imagesAreHotlinked_neverTouchesMediaMirror() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}")
                .build();
        when(fetcher.fetchBytes("https://api.github.com/repos/octocat/hello-world/git/trees/main?recursive=1"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "docs/guide.md", "sha-a")).thenReturn(false);
        when(fetcher.fetchBytes("https://raw.githubusercontent.com/octocat/hello-world/main/docs/guide.md"))
                .thenReturn(BODY_WITH_IMAGE.getBytes(StandardCharsets.UTF_8));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source, new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), eq(source), eq("docs/guide.md"), any(),
                bodyCaptor.capture(), eq(false), eq("sha-a"));
        assertTrue(bodyCaptor.getValue()
                        .contains("https://raw.githubusercontent.com/octocat/hello-world/main/docs/img/step1.png"),
                "ảnh repo public phải hotlink raw.githubusercontent.com:\n" + bodyCaptor.getValue());
        verifyNoInteractions(mediaMirrorService);
    }

    @Test
    void privateRepo_imagesAreMirrored_neverProducesRawGithubusercontentUrl() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"private-repo\",\"branch\":\"main\","
                        + "\"connectionId\":\"conn-1\"}")
                .build();
        when(connectionService.getValidInstallationToken("t1")).thenReturn("tok-abc");
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/git/trees/main?recursive=1",
                "tok-abc", "application/vnd.github+json"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "docs/guide.md", "sha-a")).thenReturn(false);
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/guide.md?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn(BODY_WITH_IMAGE.getBytes(StandardCharsets.UTF_8));
        byte[] imageBytes = {1, 2, 3};
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/img/step1.png?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn(imageBytes);
        when(mediaMirrorService.mirrorBytes("t1", "src-1", imageBytes, "image/png", "docs/img/step1.png"))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/step1.png"));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source, new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), eq(source), eq("docs/guide.md"), any(),
                bodyCaptor.capture(), eq(false), eq("sha-a"));
        String body = bodyCaptor.getValue();
        assertTrue(body.contains("https://s3/step1.png"), "ảnh repo private phải trỏ về URL đã mirror:\n" + body);
        assertFalse(body.contains("raw.githubusercontent.com"),
                "repo private không được sinh URL raw.githubusercontent.com nào:\n" + body);
    }

    @Test
    void privateRepo_mirrorFails_removesImageTagInsteadOfLeavingBrokenRelativePath() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"private-repo\",\"branch\":\"main\","
                        + "\"connectionId\":\"conn-1\"}")
                .build();
        when(connectionService.getValidInstallationToken("t1")).thenReturn("tok-abc");
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/git/trees/main?recursive=1",
                "tok-abc", "application/vnd.github+json"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "docs/guide.md", "sha-a")).thenReturn(false);
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/guide.md?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn(BODY_WITH_IMAGE.getBytes(StandardCharsets.UTF_8));
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/img/step1.png?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenThrow(new java.io.IOException("timeout"));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source, new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("u1"), eq(source), eq("docs/guide.md"), any(),
                bodyCaptor.capture(), eq(false), eq("sha-a"));
        String body = bodyCaptor.getValue();
        assertFalse(body.contains("./img/step1.png"),
                "mirror lỗi phải xoá hẳn thẻ ảnh, không để lại đường dẫn tương đối chắc chắn vỡ:\n" + body);
        assertFalse(body.contains("![Bước 1]"), "cả thẻ ảnh phải bị xoá, không chỉ mỗi URL:\n" + body);
        assertTrue(body.contains("# Hướng dẫn"), "phần nội dung còn lại không được ảnh hưởng:\n" + body);
    }

    @Test
    void privateRepo_afterMirroring_linksAssetToTheSavedContent() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"private-repo\",\"branch\":\"main\","
                        + "\"connectionId\":\"conn-1\"}")
                .build();
        when(connectionService.getValidInstallationToken("t1")).thenReturn("tok-abc");
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/git/trees/main?recursive=1",
                "tok-abc", "application/vnd.github+json"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "docs/guide.md", "sha-a")).thenReturn(false);
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/guide.md?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn(BODY_WITH_IMAGE.getBytes(StandardCharsets.UTF_8));
        byte[] imageBytes = {1, 2, 3};
        when(apiClient.fetchAuthenticated(
                "https://api.github.com/repos/octocat/private-repo/contents/docs/img/step1.png?ref=main",
                "tok-abc", "application/vnd.github.raw+json"))
                .thenReturn(imageBytes);
        when(mediaMirrorService.mirrorBytes("t1", "src-1", imageBytes, "image/png", "docs/img/step1.png"))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/step1.png"));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);
        when(upserter.findContentId("t1", "src-1", "docs/guide.md"))
                .thenReturn(java.util.Optional.of("content-1"));

        connector().sync("run-1", "t1", "u1", source, new SourceSyncRunService.RunCounters());

        verify(mediaMirrorService).linkAssets("content-1", java.util.List.of("asset-1"));
    }

    @Test
    void publicRepo_neverCallsFindContentIdOrLinkAssets() throws Exception {
        KnowledgeSource source = KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.GITHUB)
                .config("{\"owner\":\"octocat\",\"repo\":\"hello-world\",\"branch\":\"main\"}")
                .build();
        when(fetcher.fetchBytes("https://api.github.com/repos/octocat/hello-world/git/trees/main?recursive=1"))
                .thenReturn(TREE_JSON.getBytes(StandardCharsets.UTF_8));
        when(upserter.isUnchanged("t1", "src-1", "docs/guide.md", "sha-a")).thenReturn(false);
        when(fetcher.fetchBytes("https://raw.githubusercontent.com/octocat/hello-world/main/docs/guide.md"))
                .thenReturn(BODY_WITH_IMAGE.getBytes(StandardCharsets.UTF_8));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source, new SourceSyncRunService.RunCounters());

        verify(upserter, org.mockito.Mockito.never()).findContentId(any(), any(), any());
        verify(mediaMirrorService, org.mockito.Mockito.never()).linkAssets(any(), any());
    }
}
