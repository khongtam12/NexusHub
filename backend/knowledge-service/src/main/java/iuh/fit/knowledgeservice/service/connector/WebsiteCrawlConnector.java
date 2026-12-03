package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.QualityReason;
import iuh.fit.knowledgeservice.service.HtmlContentExtractor;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.CrawlConfig;
import iuh.fit.knowledgeservice.service.crawl.PageQualityEvaluator;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.UrlNormalizer;
import iuh.fit.knowledgeservice.service.crawl.WebCrawler;
import iuh.fit.knowledgeservice.service.media.MediaLimits;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class WebsiteCrawlConnector implements SourceConnector {

    private static final int PROGRESS_FLUSH_EVERY = 5;

    static final String SKIP_NOT_HTML = "NOT_HTML";
    static final String SKIP_ROBOTS = "ROBOTS_DISALLOWED";
    static final String SKIP_FILTERED = "FILTERED";

    private final SourceSyncRunService runService;
    private final SourceContentUpserter upserter;
    private final WebCrawler webCrawler;
    private final SafeHttpFetcher fetcher;
    private final MediaMirrorService mediaMirrorService;
    private final MediaLimits mediaLimits;
    private final PageQualityEvaluator qualityEvaluator;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.WEBSITE_CRAWL;
    }

    @Override
    public String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        CrawlConfig config = CrawlConfig.parse(objectMapper, source.getConfig());
        WebCrawler.DiscoveryResult discovery = webCrawler.discover(config);

        counters.found = discovery.pages().size();
        counters.skip(SKIP_ROBOTS, discovery.skippedByRobots());
        counters.skip(SKIP_FILTERED, discovery.skippedByFilter());
        runService.saveProgress(runId, counters);

        String seedUrl = UrlNormalizer.normalize(config.getUrl()).orElse(config.getUrl());
        Set<String> seenRefs = new LinkedHashSet<>();
        Set<String> seenBodyHashes = new HashSet<>();
        String firstPageError = null;

        for (WebCrawler.DiscoveredPage page : discovery.pages()) {
            try {
                byte[] html = page.html();
                String finalUrl = page.finalUrl();
                if (html == null) {
                    SafeHttpFetcher.FetchResult result = fetcher.fetch(page.url());
                    if (!result.isHtml()) {
                        counters.skip(SKIP_NOT_HTML);
                        continue;
                    }
                    html = result.getBody();
                    if (result.getFinalUrl() != null) {
                        finalUrl = result.getFinalUrl();
                    }
                }
                Document doc = Jsoup.parse(new String(html, StandardCharsets.UTF_8), page.url());
                // Read before extract(): it strips the forms, scripts and noscript tags these signals come from.
                PageQualityEvaluator.PageSignals signals = PageQualityEvaluator.readSignals(doc);
                HtmlContentExtractor.ExtractResult extracted = HtmlContentExtractor.extract(doc);
                counters.videosSkipped += extracted.selfHostedVideoCount();
                String rawBody = withOgVideoFallback(extracted.markdown(), doc, config);

                PageQualityEvaluator.Result quality =
                        qualityEvaluator.evaluate(signals, page.url(), finalUrl, rawBody, seenBodyHashes);
                if (quality.verdict() == PageQualityEvaluator.Verdict.REJECT) {
                    log.info("Bỏ qua trang {} ({}, {} từ)", page.url(), quality.reason(), quality.wordCount());
                    counters.skip(quality.reason().name());
                    continue;
                }
                QualityReason qualityFlag = quality.verdict() == PageQualityEvaluator.Verdict.SUSPECT
                        ? quality.reason() : null;

                String title = !doc.title().isBlank() ? doc.title() : page.url();
                String rawHash = SourceContentUpserter.sha256(rawBody);

                seenRefs.add(page.url());

                if (upserter.isUnchanged(tenantId, source.getId(), page.url(), rawHash)) {
                    counters.unchanged++;
                } else {
                    MirrorImagesResult mirrorResult =
                            mirrorImages(tenantId, source, rawBody, extracted.imageUrls(), counters);
                    applyOutcome(counters,
                            upserter.upsertPage(tenantId, userId, source, page.url(), title, mirrorResult.body(),
                                    page.url().equals(seedUrl), rawHash, qualityFlag));
                    if (qualityFlag != null) {
                        counters.flagged++;
                    }
                    linkMirroredAssets(tenantId, source, page.url(), mirrorResult.assetIds());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                log.info("Trang {} lỗi: {}", page.url(), e.getMessage());
                counters.failed++;
                if (firstPageError == null) {
                    firstPageError = page.url() + " -> " + e.getMessage();
                }
            }

            if ((counters.created + counters.updated + counters.unchanged + counters.failed) % PROGRESS_FLUSH_EVERY == 0) {
                runService.saveProgress(runId, counters);
            }
        }

        counters.missing = upserter.handleMissingPages(tenantId, source.getId(), seenRefs, config.isPruneMissing());
        return firstPageError;
    }

    private String withOgVideoFallback(String markdown, Document doc, CrawlConfig config) {
        if (config.getMode() != CrawlConfig.CrawlMode.SINGLE_PAGE || markdown.contains("```video")) {
            return markdown;
        }
        String ogVideo = HtmlContentExtractor.extractOgVideoEmbed(doc);
        if (ogVideo == null) {
            return markdown;
        }
        String fence = "```video\n" + ogVideo + "\n```";
        return markdown.isBlank() ? fence : markdown + "\n\n" + fence;
    }

    private record MirrorImagesResult(String body, List<String> assetIds) {
    }

    private MirrorImagesResult mirrorImages(String tenantId, KnowledgeSource source, String rawBody,
            List<String> imageUrls, SourceSyncRunService.RunCounters counters) throws InterruptedException {
        counters.imagesFound += imageUrls.size();
        int cap = mediaLimits.getMaxImagesPerCrawlPage();
        List<String> toProcess = imageUrls.size() > cap ? imageUrls.subList(0, cap) : imageUrls;
        counters.imagesSkipped += imageUrls.size() - toProcess.size();

        String body = rawBody;
        List<String> assetIds = new ArrayList<>();
        for (String url : toProcess) {
            try {
                MirroredMedia mirrored = mediaMirrorService.mirror(tenantId, source.getId(), url);
                if (mirrored != null) {
                    body = body.replace(url, mirrored.getPublicUrl());
                    assetIds.add(mirrored.getAssetId());
                    counters.imagesMirrored++;
                } else {
                    counters.imagesSkipped++;
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (IOException | RuntimeException e) {
                log.info("Mirror ảnh {} lỗi (source={}), giữ URL gốc: {}", url, source.getId(), e.getMessage());
                counters.imagesSkipped++;
            }
        }
        return new MirrorImagesResult(body, assetIds);
    }

    private void linkMirroredAssets(String tenantId, KnowledgeSource source, String externalRef,
            List<String> assetIds) {
        if (assetIds.isEmpty()) {
            return;
        }
        upserter.findContentId(tenantId, source.getId(), externalRef)
                .ifPresent(contentId -> mediaMirrorService.linkAssets(contentId, assetIds));
    }
}
