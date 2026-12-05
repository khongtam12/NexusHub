package iuh.fit.knowledgeservice.service.media;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.FeignException;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.dto.response.PublicFileInfo;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersionMedia;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.KnowledgePdfStorage;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Lets anonymous Help Center readers reach the files of a public article: attachments of a written
 * article and the original upload of a file-based one. Every check goes through {@link PublicArticleAccess},
 * and attachments must appear in the published text, so a file added to a draft stays private.
 */
@Service
@RequiredArgsConstructor
public class PublicArticleFiles {

    public enum Mode {
        VIEW, DOWNLOAD;

        public static Mode parse(String value) {
            if (value == null || value.isBlank() || "download".equalsIgnoreCase(value)) {
                return DOWNLOAD;
            }
            if ("view".equalsIgnoreCase(value)) {
                return VIEW;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "mode must be view or download");
        }

        String disposition() {
            return this == VIEW ? "inline" : "attachment";
        }
    }

    public record PublicFiles(PublicFileInfo originalFile, List<PublicFileInfo> attachments) {
        static final PublicFiles NONE = new PublicFiles(null, List.of());
    }

    private static final String VIDEO = "video/mp4";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final PublicArticleAccess access;
    private final KnowledgeContentVersionMediaRepository versionMedia;
    private final KnowledgeSourceRepository sources;
    private final KnowledgePdfStorage pdfStorage;
    private final StorageServiceClient storage;

    @Value("${storage.internal-token:}")
    private String token;

    /** Files to show for an article, or none when the article is not publicly visible. Never throws 404. */
    @Transactional(readOnly = true)
    public PublicFiles describe(String tenantId, String contentId) {
        PublicArticleAccess.PublishedArticle article;
        try {
            article = access.requirePublished(tenantId, contentId);
        } catch (ResponseStatusException e) {
            return PublicFiles.NONE;
        }
        PublicFileInfo original = originalFile(article.content()).map(OriginalFile::info).orElse(null);
        List<PublicFileInfo> attachments = publishedAttachments(tenantId, article).values().stream()
                .map(PublicArticleFiles::attachmentInfo)
                .toList();
        return new PublicFiles(original, attachments);
    }

    @Transactional(readOnly = true)
    public KnowledgePdfReadResponse attachmentUrl(String tenantId, String contentId, String assetId, Mode mode) {
        var article = access.requirePublished(tenantId, contentId);
        var row = publishedAttachments(tenantId, article).get(assetId);
        if (row == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Attachment not found");
        }
        MediaAsset asset = row.getAsset();
        requireViewable(mode, asset.getContentType());
        try {
            return storage.readKnowledgeAttachment(requireToken(), new StorageServiceClient.KnowledgeAttachmentReadRequest(
                    tenantId, contentId, asset.getS3Key(), row.getSourceLocator(), asset.getContentType(),
                    mode.disposition()));
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare the file");
        }
    }

    @Transactional(readOnly = true)
    public KnowledgePdfReadResponse originalFileUrl(String tenantId, String contentId, Mode mode) {
        var article = access.requirePublished(tenantId, contentId);
        OriginalFile original = originalFile(article.content())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Original file not found"));
        requireViewable(mode, original.info().contentType());
        return pdfStorage.createReadUrl(tenantId, original.source().getConfig(), mode.disposition(),
                original.info().fileName());
    }

    private record OriginalFile(KnowledgeSource source, PublicFileInfo info) {
    }

    /** The uploaded file behind a file-based article. Extend per connector as more upload formats arrive. */
    private Optional<OriginalFile> originalFile(KnowledgeContent content) {
        if (content.getSourceId() == null || content.getSourceId().isBlank()) {
            return Optional.empty();
        }
        return sources.findByIdAndTenantId(content.getSourceId(), content.getTenantId())
                .filter(source -> source.getConnectorKind() == ConnectorKind.PDF_UPLOAD)
                .flatMap(source -> {
                    try {
                        pdfStorage.requireOwnedKey(content.getTenantId(), source.getConfig());
                    } catch (ResponseStatusException e) {
                        return Optional.empty();
                    }
                    String name = Optional.ofNullable(source.getName()).filter(n -> !n.isBlank()).orElse("document");
                    String fileName = name.toLowerCase(Locale.ROOT).endsWith(".pdf") ? name : name + ".pdf";
                    return Optional.of(new OriginalFile(source, new PublicFileInfo(source.getId(), fileName,
                            FileTypeSniffer.PDF, sizeBytes(source.getConfig()), "pdf", true)));
                });
    }

    /**
     * Attachments of the published version, in display order, keyed by asset id. A row counts only when the
     * immutable published text links it and it lives in this article's attachment namespace.
     */
    private Map<String, KnowledgeContentVersionMedia> publishedAttachments(String tenantId,
            PublicArticleAccess.PublishedArticle article) {
        String body = article.publishedBody();
        if (body == null || article.version() == null) {
            return Map.of();
        }
        String contentId = article.content().getId();
        Set<String> referenced = Pattern.compile("]\\(/api/v1/knowledge/contents/" + Pattern.quote(contentId)
                        + "/attachments/([0-9a-fA-F-]{36})\\)")
                .matcher(body).results().map(match -> match.group(1)).collect(Collectors.toSet());
        if (referenced.isEmpty()) {
            return Map.of();
        }
        String prefix = KnowledgeArticleAttachments.STORAGE_PREFIX + tenantId + "/" + contentId + "/";
        Map<String, KnowledgeContentVersionMedia> result = new LinkedHashMap<>();
        for (var row : versionMedia.findByVersionIdOrderByDisplayOrderAsc(article.version().getId())) {
            MediaAsset asset = row.getAsset();
            if (asset != null && referenced.contains(asset.getId())
                    && tenantId.equals(asset.getTenantId())
                    && asset.getS3Key() != null && asset.getS3Key().startsWith(prefix)
                    && !VIDEO.equals(asset.getContentType())
                    && !FileTypeSniffer.isBlocked(row.getSourceLocator())) {
                result.putIfAbsent(asset.getId(), row);
            }
        }
        return result;
    }

    private static PublicFileInfo attachmentInfo(KnowledgeContentVersionMedia row) {
        MediaAsset asset = row.getAsset();
        String type = asset.getContentType() == null ? FileTypeSniffer.OCTET_STREAM : asset.getContentType();
        String fileName = row.getSourceLocator() == null || row.getSourceLocator().isBlank()
                ? "attachment" : row.getSourceLocator();
        return new PublicFileInfo(asset.getId(), fileName, type, asset.getByteSize(), FileTypeSniffer.kind(fileName),
                FileTypeSniffer.isPreviewable(type));
    }

    private static void requireViewable(Mode mode, String contentType) {
        if (mode == Mode.VIEW && !FileTypeSniffer.isPreviewable(contentType)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "This file can only be downloaded");
        }
    }

    private static Long sizeBytes(String config) {
        try {
            JsonNode size = JSON.readTree(config == null ? "{}" : config).path("sizeBytes");
            return size.canConvertToLong() && size.asLong() > 0 ? size.asLong() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private String requireToken() {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "File storage is not configured");
        }
        return token;
    }
}
