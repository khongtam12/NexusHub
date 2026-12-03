package iuh.fit.knowledgeservice.service.media;

import feign.FeignException;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.KnowledgePdfReadResponse;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

@Service
@RequiredArgsConstructor
public class KnowledgeArticleAttachments {
    static final String STORAGE_PREFIX = "knowledge-attachments/v2/";
    private static final String PATH = "/api/v1/knowledge/contents/";
    private static final int MAX_BYTES = 5 * 1024 * 1024;
    private static final String VIDEO = "video/mp4";
    private final KnowledgeContentRepository contents;
    private final ContentMediaRepository links;
    private final MediaAssetRepository assets;
    private final StorageServiceClient storage;

    @Value("${storage.internal-token:}")
    private String token;

    @Transactional
    public String upload(String tenantId, String contentId, MultipartFile file) throws IOException {
        var content = requireContent(tenantId, contentId);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Archived content cannot be edited");
        }
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Attachment is empty");
        if (file.getSize() > MAX_BYTES) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Attachment exceeds 5 MiB");
        }
        String fileName = safeName(file.getOriginalFilename());
        if (FileTypeSniffer.isBlocked(fileName)) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE,
                    "This file type cannot be attached because it could run code when opened");
        }
        byte[] bytes = file.getBytes();
        String contentType = FileTypeSniffer.detect(fileName, bytes);
        // Domain separate the digest from images, and preserve file names per article.
        String digest = MediaMirrorService.sha256Hex(("article-attachment:" + contentId + "\n" + fileName + "\n"
                + MediaMirrorService.sha256Hex(bytes)).getBytes(StandardCharsets.UTF_8));
        String key = prefix(tenantId, contentId) + digest;
        var asset = assets.findByTenantIdAndSha256(tenantId, digest).orElseGet(() -> {
            try {
                storage.storeKnowledgeAttachment(requireToken(), tenantId, contentId, key, bytes);
            } catch (FeignException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not store attachment");
            }
            return assets.save(MediaAsset.builder().tenantId(tenantId).sha256(digest).s3Key(key)
                    .publicUrl("").byteSize(bytes.length).contentType(contentType).build());
        });
        if (!key.equals(asset.getS3Key())) throw notFound();
        if (!links.existsByContentIdAndAsset_Id(contentId, asset.getId())) {
            links.save(ContentMedia.builder().content(content).asset(asset)
                    .sourceLocator(fileName).displayOrder(Integer.MAX_VALUE).build());
        }
        return reference(contentId, asset.getId());
    }

    @Transactional(readOnly = true)
    public KnowledgePdfReadResponse downloadUrl(String tenantId, String contentId, String assetId) {
        var content = requireContent(tenantId, contentId);
        if (!Objects.toString(content.getBody(), "").contains("](" + reference(contentId, assetId) + ")")) {
            throw notFound();
        }
        var link = links.findByContentIdAndAsset_Id(contentId, assetId)
                .filter(item -> tenantId.equals(item.getAsset().getTenantId())
                        && !VIDEO.equals(item.getAsset().getContentType())
                        && item.getAsset().getS3Key().startsWith(prefix(tenantId, contentId)))
                .orElseThrow(KnowledgeArticleAttachments::notFound);
        try {
            return storage.readKnowledgeAttachment(requireToken(), new StorageServiceClient.KnowledgeAttachmentReadRequest(
                    tenantId, contentId, link.getAsset().getS3Key(), link.getSourceLocator()));
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare attachment download");
        }
    }

    public record VideoUpload(String assetId, String uploadUrl, java.time.Instant expiresAt,
                              java.util.Map<String, java.util.List<String>> requiredHeaders) {}

    @Transactional
    public VideoUpload startVideo(String tenantId, String contentId, long size) {
        requireEditable(tenantId, contentId);
        if (size < 12 || size > 200L * 1024 * 1024) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid MP4 size (maximum 200 MiB)");
        }
        String digest = MediaMirrorService.sha256Hex(("article-video:" + java.util.UUID.randomUUID())
                .getBytes(StandardCharsets.UTF_8));
        String key = prefix(tenantId, contentId) + digest;
        try {
            var grant = storage.createKnowledgeVideoUpload(requireToken(),
                    new StorageServiceClient.KnowledgeVideoRequest(tenantId, contentId, key, size));
            // Until verified, there is no ContentMedia link and the orphan job can clean it up.
            var asset = assets.save(MediaAsset.builder().tenantId(tenantId).sha256(digest).s3Key(key)
                    .publicUrl("").byteSize(size).contentType(VIDEO).build());
            return new VideoUpload(asset.getId(), grant.uploadUrl(), grant.expiresAt(), grant.requiredHeaders());
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare video upload");
        }
    }

    @Transactional
    public String completeVideo(String tenantId, String contentId, String assetId) {
        var content = requireEditable(tenantId, contentId);
        var asset = assets.lockByIdAndTenantId(assetId, tenantId)
                .filter(a -> isScopedVideo(a, tenantId, contentId)).orElseThrow(KnowledgeArticleAttachments::notFound);
        if (!links.existsByContentIdAndAsset_Id(contentId, assetId)) {
            try {
                if (!storage.verifyKnowledgeVideo(requireToken(), videoRequest(tenantId, contentId, asset))) {
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Uploaded file is not a valid MP4");
                }
                links.save(ContentMedia.builder().content(content).asset(asset)
                        .sourceLocator("manual-video").displayOrder(Integer.MAX_VALUE).build());
            } catch (FeignException e) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not verify video upload");
            }
        }
        return "asset:" + assetId;
    }

    @Transactional(readOnly = true)
    public KnowledgePdfReadResponse videoUrl(String tenantId, String contentId, String assetId) {
        var content = requireContent(tenantId, contentId);
        // Only grant playback for a saved video fence, never from a caller-supplied S3 key.
        var fence = java.util.regex.Pattern.compile("(?m)^ {0,3}```video[ \\t]*\\R[ \\t]*asset:"
                + java.util.regex.Pattern.quote(assetId) + "[ \\t]*\\R {0,3}```[ \\t]*$");
        if (!fence.matcher(Objects.toString(content.getBody(), "")).find()) throw notFound();
        var link = links.findByContentIdAndAsset_Id(contentId, assetId)
                .filter(item -> isScopedVideo(item.getAsset(), tenantId, contentId))
                .orElseThrow(KnowledgeArticleAttachments::notFound);
        try {
            return storage.readKnowledgeVideo(requireToken(), videoRequest(tenantId, contentId, link.getAsset()));
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare video playback");
        }
    }

    private KnowledgeContent requireEditable(String tenantId, String contentId) {
        var content = requireContent(tenantId, contentId);
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Archived content cannot be edited");
        }
        return content;
    }

    private static boolean isScopedVideo(MediaAsset asset, String tenantId, String contentId) {
        return VIDEO.equals(asset.getContentType()) && tenantId.equals(asset.getTenantId())
                && asset.getS3Key().startsWith(prefix(tenantId, contentId));
    }

    private static StorageServiceClient.KnowledgeVideoRequest videoRequest(
            String tenantId, String contentId, MediaAsset asset) {
        return new StorageServiceClient.KnowledgeVideoRequest(tenantId, contentId, asset.getS3Key(), asset.getByteSize());
    }

    void delete(MediaAsset asset) {
        String key = asset.getS3Key();
        String[] segments = key.substring(STORAGE_PREFIX.length()).split("/", -1);
        if (segments.length != 3 || !asset.getTenantId().equals(segments[0])) {
            throw new IllegalArgumentException("Invalid stored article attachment key");
        }
        storage.deleteKnowledgeAttachment(requireToken(), asset.getTenantId(), segments[1], key);
    }

    static boolean isAttachment(MediaAsset asset) {
        return asset.getS3Key() != null && asset.getS3Key().startsWith(STORAGE_PREFIX);
    }

    private KnowledgeContent requireContent(String tenantId, String contentId) {
        return contents.findByIdAndTenantId(contentId, tenantId).orElseThrow(KnowledgeArticleAttachments::notFound);
    }

    private String requireToken() {
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Attachment storage is not configured");
        }
        return token;
    }

    private static String prefix(String tenantId, String contentId) {
        return STORAGE_PREFIX + tenantId + "/" + contentId + "/";
    }

    private static String reference(String contentId, String assetId) {
        return PATH + contentId + "/attachments/" + assetId;
    }

    private static String safeName(String name) {
        String cleaned = Objects.toString(name, "").replaceAll("[\\p{Cntrl}/\\\\]", "_").strip();
        if (cleaned.length() > 200) cleaned = cleaned.substring(cleaned.length() - 200);
        return cleaned.isEmpty() ? "attachment" : cleaned;
    }

    private static ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Article attachment not found");
    }
}
