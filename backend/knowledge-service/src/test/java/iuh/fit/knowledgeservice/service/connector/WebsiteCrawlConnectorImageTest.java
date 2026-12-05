package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.PageQualityEvaluator;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.WebCrawler;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebsiteCrawlConnectorImageTest {

    private static final String SEED_URL = "https://blog.example.com/post";

    @Mock
    private SourceSyncRunService runService;
    @Mock
    private SourceContentUpserter upserter;
    @Mock
    private WebCrawler webCrawler;
    @Mock
    private SafeHttpFetcher fetcher;
    @Mock
    private MediaMirrorService mediaMirrorService;

    private WebsiteCrawlConnector connector(int maxImagesPerCrawlPage) {
        MediaLimits limits = new MediaLimits(5L * 1024 * 1024, maxImagesPerCrawlPage, 100, List.of("image/png"));
        return new WebsiteCrawlConnector(runService, upserter, webCrawler, fetcher, mediaMirrorService, limits,
                new PageQualityEvaluator(0, 0, 1.0));
    }

    private static KnowledgeSource source() {
        return KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .config("{\"url\":\"" + SEED_URL + "\",\"mode\":\"SINGLE_PAGE\"}")
                .build();
    }

    private static String htmlWithImages(int count) {
        StringBuilder body = new StringBuilder("<html><body><main><h1>Bài viết</h1>");
        for (int i = 1; i <= count; i++) {
            body.append("<p>Đoạn ").append(i).append("</p>")
                    .append("<img src=\"/img/pic").append(i).append(".png\" alt=\"Ảnh ").append(i).append("\">");
        }
        return body.append("</main></body></html>").toString();
    }

    private void mockSinglePageDiscovery(String html) throws Exception {
        when(webCrawler.discover(any())).thenReturn(
                new WebCrawler.DiscoveryResult(List.of(new WebCrawler.DiscoveredPage(SEED_URL, null)), 0, 0));
        when(fetcher.fetch(SEED_URL)).thenReturn(
                new SafeHttpFetcher.FetchResult(html.getBytes(StandardCharsets.UTF_8), "text/html", SEED_URL));
    }

    @Test
    void unchangedPage_neverCallsMirror() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(2));
        when(upserter.isUnchanged(eq("t1"), eq("src-1"), eq(SEED_URL), anyString())).thenReturn(true);

        connector(30).sync("run-1", "t1", "user-1", source(), new SourceSyncRunService.RunCounters());

        verifyNoInteractions(mediaMirrorService);
        verify(upserter, never()).upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any());
    }

    @Test
    void changedPage_mirrorsEveryImageFound() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(2));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(mediaMirrorService.mirror(eq("t1"), eq("src-1"), anyString()))
                .thenReturn(new MirroredMedia("asset-x", "https://s3/mirrored.png"));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector(30).sync("run-1", "t1", "user-1", source(), counters);

        verify(mediaMirrorService, times(2)).mirror(eq("t1"), eq("src-1"), anyString());
        assertEquals(2, counters.imagesFound);
        assertEquals(2, counters.imagesMirrored);
        assertEquals(0, counters.imagesSkipped);
    }

    @Test
    void tooManyImages_capsAtConfiguredLimit() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(5));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(mediaMirrorService.mirror(anyString(), anyString(), anyString()))
                .thenReturn(new MirroredMedia("asset-x", "https://s3/mirrored.png"));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector(3).sync("run-1", "t1", "user-1", source(), counters);

        verify(mediaMirrorService, times(3)).mirror(anyString(), anyString(), anyString());
        assertEquals(5, counters.imagesFound);
        assertEquals(3, counters.imagesMirrored);
        assertEquals(2, counters.imagesSkipped);
    }

    @Test
    void mirrorFailsOnOneImage_keepsOriginalUrlAndStillUpserts() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(2));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(mediaMirrorService.mirror(eq("t1"), eq("src-1"), eq("https://blog.example.com/img/pic1.png")))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/pic1.png"));
        when(mediaMirrorService.mirror(eq("t1"), eq("src-1"), eq("https://blog.example.com/img/pic2.png")))
                .thenThrow(new IOException("timeout"));
        when(upserter.upsertPage(anyString(), anyString(), any(), anyString(), anyString(), anyString(), anyBoolean(),
                anyString(), any())).thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector(30).sync("run-1", "t1", "user-1", source(), counters);

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(eq("t1"), eq("user-1"), any(), eq(SEED_URL), anyString(), bodyCaptor.capture(),
                eq(true), anyString(), any());
        String body = bodyCaptor.getValue();
        assertTrue(body.contains("https://s3/pic1.png"), "ảnh mirror thành công phải dùng URL S3:\n" + body);
        assertTrue(body.contains("https://blog.example.com/img/pic2.png"),
                "ảnh mirror lỗi phải giữ nguyên URL gốc:\n" + body);
        assertEquals(1, counters.imagesMirrored);
        assertEquals(1, counters.imagesSkipped);
    }

    @Test
    void afterMirroring_linksAssetsToTheSavedContent() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(2));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(mediaMirrorService.mirror(eq("t1"), eq("src-1"), eq("https://blog.example.com/img/pic1.png")))
                .thenReturn(new MirroredMedia("asset-1", "https://s3/pic1.png"));
        when(mediaMirrorService.mirror(eq("t1"), eq("src-1"), eq("https://blog.example.com/img/pic2.png")))
                .thenReturn(new MirroredMedia("asset-2", "https://s3/pic2.png"));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);
        when(upserter.findContentId("t1", "src-1", SEED_URL)).thenReturn(java.util.Optional.of("content-1"));

        connector(30).sync("run-1", "t1", "user-1", source(), new SourceSyncRunService.RunCounters());

        verify(mediaMirrorService).linkAssets(eq("content-1"), eq(List.of("asset-1", "asset-2")));
    }

    @Test
    void mirrorProducesNoAssets_doesNotCallFindContentIdOrLinkAssets() throws Exception {
        mockSinglePageDiscovery(htmlWithImages(0));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector(30).sync("run-1", "t1", "user-1", source(), new SourceSyncRunService.RunCounters());

        verify(upserter, never()).findContentId(any(), any(), any());
        verify(mediaMirrorService, never()).linkAssets(any(), any());
    }
}
