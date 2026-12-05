package iuh.fit.knowledgeservice.service.connector;

import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.QualityReason;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.PageQualityEvaluator;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.WebCrawler;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WebsiteCrawlConnectorQualityTest {

    private static final String SEED_URL = "https://site.example.com/page";

    private static final String ARTICLE_TEXT = "Resetting a password takes only a minute. Open the sign-in page, choose "
            + "the forgot password link, enter the email address registered on the account and submit the form. "
            + "A reset link arrives by email and stays valid for thirty minutes. Follow it, choose a new password "
            + "with at least twelve characters and sign in again. If no email arrives, check the spam folder or "
            + "ask a workspace administrator to confirm the address and send the link again from the members page.";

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
                PageQualityEvaluator.withDefaults());
    }

    private static KnowledgeSource source() {
        return KnowledgeSource.builder().id("src-1").tenantId("t1")
                .connectorKind(ConnectorKind.WEBSITE_CRAWL)
                .config("{\"url\":\"" + SEED_URL + "\",\"mode\":\"CRAWL\"}")
                .build();
    }

    private static byte[] html(String body) {
        return ("<html><head><title>Page</title></head><body>" + body + "</body></html>")
                .getBytes(StandardCharsets.UTF_8);
    }

    private static WebCrawler.DiscoveredPage crawled(String url, String body) {
        return new WebCrawler.DiscoveredPage(url, html(body), url);
    }

    @Test
    void signInWall_isSkippedWithReason_andNoContentIsCreated() throws Exception {
        when(webCrawler.discover(any())).thenReturn(new WebCrawler.DiscoveryResult(List.of(
                crawled(SEED_URL, "<form><input type=\"email\"><input type=\"password\">"
                        + "<button>Log in</button></form><p>Log in to see more.</p>")), 2, 1));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source(), counters);

        verify(upserter, never()).upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any());
        assertThat(counters.skipped).isEqualTo(4);
        assertThat(counters.skipReasons).containsExactlyInAnyOrderEntriesOf(Map.of(
                "LOGIN_REQUIRED", 1, WebsiteCrawlConnector.SKIP_ROBOTS, 2, WebsiteCrawlConnector.SKIP_FILTERED, 1));
    }

    @Test
    void fetchRedirectedToSignInPath_isSkipped() throws Exception {
        when(webCrawler.discover(any())).thenReturn(new WebCrawler.DiscoveryResult(
                List.of(new WebCrawler.DiscoveredPage(SEED_URL, null)), 0, 0));
        when(fetcher.fetch(SEED_URL)).thenReturn(new SafeHttpFetcher.FetchResult(
                html("<main><p>" + ARTICLE_TEXT + "</p></main>"), "text/html",
                "https://site.example.com/login?next=%2Fpage"));

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source(), counters);

        verify(upserter, never()).upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any());
        assertThat(counters.skipReasons).containsEntry("LOGIN_REQUIRED", 1);
    }

    @Test
    void shortPage_isSavedWithQualityFlag_andCountedAsFlagged() throws Exception {
        when(webCrawler.discover(any())).thenReturn(new WebCrawler.DiscoveryResult(List.of(
                crawled(SEED_URL, "<main><h1>Status</h1><p>All systems are operating normally. Last checked a few "
                        + "minutes ago by our monitoring service, which runs every five minutes across every "
                        + "region we serve.</p></main>")), 0, 0));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source(), counters);

        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq(SEED_URL), anyString(), anyString(), eq(true),
                anyString(), eq(QualityReason.THIN_CONTENT));
        assertThat(counters.created).isEqualTo(1);
        assertThat(counters.flagged).isEqualTo(1);
    }

    @Test
    void goodArticle_isSavedWithoutFlag_andDuplicateCopyIsSkipped() throws Exception {
        String body = "<main><h1>Reset your password</h1><p>" + ARTICLE_TEXT + "</p></main>";
        when(webCrawler.discover(any())).thenReturn(new WebCrawler.DiscoveryResult(List.of(
                crawled(SEED_URL, body), crawled(SEED_URL + "/copy", body)), 0, 0));
        when(upserter.upsertPage(any(), any(), any(), any(), any(), any(), anyBoolean(), any(), any()))
                .thenReturn(SourceContentUpserter.PageOutcome.CREATED);

        SourceSyncRunService.RunCounters counters = new SourceSyncRunService.RunCounters();
        connector().sync("run-1", "t1", "u1", source(), counters);

        verify(upserter).upsertPage(eq("t1"), eq("u1"), any(), eq(SEED_URL), anyString(), anyString(), eq(true),
                anyString(), isNull());
        verify(upserter, never()).upsertPage(any(), any(), any(), eq(SEED_URL + "/copy"), any(), any(), anyBoolean(),
                any(), any());
        assertThat(counters.flagged).isZero();
        assertThat(counters.skipReasons).containsExactly(Map.entry("DUPLICATE", 1));
    }
}
