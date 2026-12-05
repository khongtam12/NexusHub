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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebsiteCrawlConnectorVideoTest {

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

    private WebsiteCrawlConnector connector() {
        MediaLimits limits = new MediaLimits(5L * 1024 * 1024, 30, 100, List.of("image/png"));
        return new WebsiteCrawlConnector(runService, upserter, webCrawler, fetcher, mediaMirrorService, limits,
                new PageQualityEvaluator(0, 0, 1.0));
    }

    private static KnowledgeSource source(String mode) {
        return KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .config("{\"url\":\"" + SEED_URL + "\",\"mode\":\"" + mode + "\"}")
                .build();
    }

    private static String htmlWithOgVideoOnly() {
        return "<html><head><meta property=\"og:video\" "
                + "content=\"https://www.youtube.com/embed/dQw4w9WgXcQ\"></head>"
                + "<body><main><h1>Bài viết</h1><p>Nội dung không có video nào.</p></main></body></html>";
    }

    private static String htmlWithOgVideoAndExistingIframe() {
        return "<html><head><meta property=\"og:video\" "
                + "content=\"https://www.youtube.com/embed/other123\"></head>"
                + "<body><main><h1>Bài viết</h1>"
                + "<iframe src=\"https://www.youtube.com/embed/dQw4w9WgXcQ\"></iframe>"
                + "</main></body></html>";
    }

    private static String htmlWithSelfHostedVideo() {
        return "<html><body><main><h1>Bài viết</h1><p>Xem video bên dưới.</p>"
                + "<video src=\"/videos/demo.mp4\" controls></video></main></body></html>";
    }

    @Test
    void singlePageMode_noVideoInBody_appendsOgVideoFence() throws Exception {
        when(webCrawler.discover(any())).thenReturn(
                new WebCrawler.DiscoveryResult(List.of(new WebCrawler.DiscoveredPage(SEED_URL, null)), 0, 0));
        when(fetcher.fetch(SEED_URL)).thenReturn(new SafeHttpFetcher.FetchResult(
                htmlWithOgVideoOnly().getBytes(StandardCharsets.UTF_8), "text/html", SEED_URL));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source("SINGLE_PAGE"), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(any(), any(), any(), any(), any(), bodyCaptor.capture(), anyBoolean(), any(), any());
        assertTrue(bodyCaptor.getValue().contains("```video\nyoutube:dQw4w9WgXcQ\n```"),
                "SINGLE_PAGE không có video nào trong body thì phải dùng og:video làm dự phòng:\n"
                        + bodyCaptor.getValue());
    }

    @Test
    void singlePageMode_bodyAlreadyHasVideo_doesNotDuplicateWithOgVideo() throws Exception {
        when(webCrawler.discover(any())).thenReturn(
                new WebCrawler.DiscoveryResult(List.of(new WebCrawler.DiscoveredPage(SEED_URL, null)), 0, 0));
        when(fetcher.fetch(SEED_URL)).thenReturn(new SafeHttpFetcher.FetchResult(
                htmlWithOgVideoAndExistingIframe().getBytes(StandardCharsets.UTF_8), "text/html", SEED_URL));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source("SINGLE_PAGE"), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(any(), any(), any(), any(), any(), bodyCaptor.capture(), anyBoolean(), any(), any());
        String body = bodyCaptor.getValue();
        long fenceCount = Pattern.compile("```video").matcher(body).results().count();
        assertEquals(1, fenceCount, "body đã có video thật thì og:video không được thêm nữa:\n" + body);
        assertTrue(body.contains("youtube:dQw4w9WgXcQ"), "phải giữ video thật trong body, không phải og:video");
        assertFalse(body.contains("other123"), "og:video không được ghi đè/thêm khi đã có video thật");
    }

    @Test
    void crawlMode_ogVideoPresent_isIgnored() throws Exception {
        byte[] html = htmlWithOgVideoOnly().getBytes(StandardCharsets.UTF_8);
        when(webCrawler.discover(any())).thenReturn(
                new WebCrawler.DiscoveryResult(List.of(new WebCrawler.DiscoveredPage(SEED_URL, html)), 0, 0));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        connector().sync("run-1", "t1", "u1", source("CRAWL"), new SourceSyncRunService.RunCounters());

        ArgumentCaptor<String> bodyCaptor = ArgumentCaptor.forClass(String.class);
        verify(upserter).upsertPage(any(), any(), any(), any(), any(), bodyCaptor.capture(), anyBoolean(), any(), any());
        assertFalse(bodyCaptor.getValue().contains("```video"),
                "mode CRAWL không được dùng og:video dự phòng:\n" + bodyCaptor.getValue());
    }

    @Test
    void selfHostedVideoTag_incrementsVideosSkippedCounter() throws Exception {
        when(webCrawler.discover(any())).thenReturn(
                new WebCrawler.DiscoveryResult(List.of(new WebCrawler.DiscoveredPage(SEED_URL, null)), 0, 0));
        when(fetcher.fetch(SEED_URL)).thenReturn(new SafeHttpFetcher.FetchResult(
                htmlWithSelfHostedVideo().getBytes(StandardCharsets.UTF_8), "text/html", SEED_URL));
        when(upserter.isUnchanged(anyString(), anyString(), anyString(), anyString())).thenReturn(false);
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source("SINGLE_PAGE"), counters);

        assertEquals(1, counters.videosSkipped);
    }
}
