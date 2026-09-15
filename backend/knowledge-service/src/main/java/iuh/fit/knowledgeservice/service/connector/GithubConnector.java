package iuh.fit.knowledgeservice.service.connector;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.service.GithubApiClient;
import iuh.fit.knowledgeservice.service.GithubConnectionService;
import iuh.fit.knowledgeservice.service.SourceContentUpserter;
import iuh.fit.knowledgeservice.service.SourceSyncRunService;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import iuh.fit.knowledgeservice.service.crawl.UrlNormalizer;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.MirroredMedia;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Component
@RequiredArgsConstructor
public class GithubConnector implements SourceConnector {

    private static final int PROGRESS_FLUSH_EVERY = 5;
    private static final Pattern MARKDOWN_H1 = Pattern.compile("^#\\s+(.+)$", Pattern.MULTILINE);

    private final SourceSyncRunService runService;
    private final SourceContentUpserter upserter;
    private final SafeHttpFetcher fetcher;
    private final GithubConnectionService connectionService;
    private final GithubApiClient apiClient;
    private final MediaMirrorService mediaMirrorService;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public ConnectorKind kind() {
        return ConnectorKind.GITHUB;
    }

    @Override
    public String sync(String runId, String tenantId, String userId, KnowledgeSource source,
            SourceSyncRunService.RunCounters counters) throws Exception {
        GithubConfig config = GithubConfig.parse(objectMapper, source.getConfig());
        String accessToken = config.isAuthenticated() ? connectionService.getValidInstallationToken(tenantId) : null;

        String treeUrl = "https://api.github.com/repos/" + config.getOwner() + "/" + config.getRepo()
                + "/git/trees/" + config.getBranch() + "?recursive=1";
        byte[] treeBytes = accessToken != null
                ? apiClient.fetchAuthenticated(treeUrl, accessToken, "application/vnd.github+json")
                : fetcher.fetchBytes(treeUrl);
        JsonNode root = objectMapper.readTree(treeBytes);

        if (root.path("truncated").asBoolean(false)) {
            throw new IllegalStateException(
                    "Repo quá lớn, GitHub Trees API trả về không đủ (truncated=true) -- thu hẹp includePatterns"
                            + " hoặc chọn branch/thư mục con nhỏ hơn");
        }

        List<JsonNode> matchedFiles = new ArrayList<>();
        for (JsonNode entry : root.path("tree")) {
            if (!"blob".equals(entry.path("type").asText())) {
                continue;
            }
            String path = entry.path("path").asText();
            if (UrlNormalizer.matchesPatterns(path, config.getIncludePatterns(), config.getExcludePatterns())) {
                matchedFiles.add(entry);
            }
        }

        int maxFiles = config.effectiveMaxFiles();
        if (matchedFiles.size() > maxFiles) {
            throw new IllegalStateException(
                    matchedFiles.size() + " file khớp includePatterns, vượt trần " + maxFiles
                            + " -- thu hẹp includePatterns hoặc đặt maxFiles nhỏ hơn");
        }

        Set<String> seenRefs = new LinkedHashSet<>();
        String firstFileError = null;
        int processed = 0;

        for (JsonNode entry : matchedFiles) {
            String path = entry.path("path").asText();
            counters.found++;
            seenRefs.add(path);
            String blobSha = entry.path("sha").asText();

            try {
                if (upserter.isUnchanged(tenantId, source.getId(), path, blobSha)) {
                    counters.unchanged++;
                } else {
                    String body = fetchContent(config, path, accessToken);
                    String title = extractTitle(body, path);
                    RewriteResult rewriteResult = rewriteImages(tenantId, source, config, path, body, accessToken);
                    applyOutcome(counters,
                            upserter.upsertPage(tenantId, userId, source, path, title, rewriteResult.body(), false,
                                    blobSha));
                    linkMirroredAssets(tenantId, source, path, rewriteResult.assetIds());
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw e;
            } catch (Exception e) {
                log.info("File {} lỗi: {}", path, e.getMessage());
                counters.failed++;
                if (firstFileError == null) {
                    firstFileError = path + " -> " + e.getMessage();
                }
            }

            processed++;
            if (processed % PROGRESS_FLUSH_EVERY == 0) {
                runService.saveProgress(runId, counters);
            }
        }

        counters.missing = upserter.handleMissingPages(tenantId, source.getId(), seenRefs, config.isPruneMissing());
        return firstFileError;
    }

    private String fetchContent(GithubConfig config, String path, String accessToken) throws Exception {
        if (accessToken != null) {
            String url = "https://api.github.com/repos/" + config.getOwner() + "/" + config.getRepo()
                    + "/contents/" + encodePath(path) + "?ref=" + config.getBranch();
            return new String(
                    apiClient.fetchAuthenticated(url, accessToken, "application/vnd.github.raw+json"),
                    StandardCharsets.UTF_8);
        }
        String url = "https://raw.githubusercontent.com/" + config.getOwner() + "/" + config.getRepo() + "/"
                + config.getBranch() + "/" + encodePath(path);
        return new String(fetcher.fetchBytes(url), StandardCharsets.UTF_8);
    }

    static String encodePath(String path) {
        String[] segments = path.split("/");
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) {
                result.append('/');
            }
            result.append(URLEncoder.encode(segments[i], StandardCharsets.UTF_8).replace("+", "%20"));
        }
        return result.toString();
    }

    private record RewriteResult(String body, List<String> assetIds) {
    }

    private RewriteResult rewriteImages(String tenantId, KnowledgeSource source, GithubConfig config, String path,
            String body, String accessToken) {
        boolean isPrivate = accessToken != null;
        String working = isPrivate ? body : GithubMarkdownRewriter.rewriteBlobLinksToRaw(body);
        List<GithubMarkdownRewriter.ImageReference> refs = GithubMarkdownRewriter.findImageReferences(working, path);

        String result = working;
        List<String> assetIds = new ArrayList<>();
        for (GithubMarkdownRewriter.ImageReference ref : refs) {
            if (ref.repoPath() == null) {
                continue;
            }
            if (isPrivate) {
                MirroredMedia mirrored = mirrorPrivateImage(tenantId, source, config, ref.repoPath(), accessToken);
                if (mirrored != null) {
                    result = result.replace(ref.reference(), mirrored.getPublicUrl());
                    assetIds.add(mirrored.getAssetId());
                } else {
                    result = result.replace(ref.fullMatch(), "");
                }
            } else {
                String replacement = GithubMarkdownRewriter.toRawUrl(config.getOwner(), config.getRepo(),
                        config.getBranch(), ref.repoPath());
                result = result.replace(ref.reference(), replacement);
            }
        }
        return new RewriteResult(result, assetIds);
    }

    private MirroredMedia mirrorPrivateImage(String tenantId, KnowledgeSource source, GithubConfig config,
            String repoPath, String accessToken) {
        try {
            String url = "https://api.github.com/repos/" + config.getOwner() + "/" + config.getRepo()
                    + "/contents/" + encodePath(repoPath) + "?ref=" + config.getBranch();
            byte[] bytes = apiClient.fetchAuthenticated(url, accessToken, "application/vnd.github.raw+json");
            return mediaMirrorService.mirrorBytes(tenantId, source.getId(), bytes,
                    guessImageContentType(repoPath), repoPath);
        } catch (Exception e) {
            log.info("Không mirror được ảnh {} (source={}): {}", repoPath, source.getId(), e.getMessage());
            return null;
        }
    }

    private void linkMirroredAssets(String tenantId, KnowledgeSource source, String externalRef,
            List<String> assetIds) {
        if (assetIds.isEmpty()) {
            return;
        }
        upserter.findContentId(tenantId, source.getId(), externalRef)
                .ifPresent(contentId -> mediaMirrorService.linkAssets(contentId, assetIds));
    }

    private static String guessImageContentType(String path) {
        String lower = path.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".png")) {
            return "image/png";
        }
        if (lower.endsWith(".jpg") || lower.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (lower.endsWith(".gif")) {
            return "image/gif";
        }
        if (lower.endsWith(".webp")) {
            return "image/webp";
        }
        return "application/octet-stream";
    }

    static String extractTitle(String body, String path) {
        Matcher matcher = MARKDOWN_H1.matcher(body);
        if (matcher.find()) {
            String heading = matcher.group(1).strip();
            if (!heading.isBlank()) {
                return heading;
            }
        }
        String fileName = path.contains("/") ? path.substring(path.lastIndexOf('/') + 1) : path;
        int dot = fileName.lastIndexOf('.');
        return dot > 0 ? fileName.substring(0, dot) : fileName;
    }
}
