package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.config.KnowledgeApiPaths;
import iuh.fit.knowledgeservice.dto.response.PresignedUrlResponse;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import iuh.fit.knowledgeservice.service.SsrfGuard;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import iuh.fit.knowledgeservice.dto.response.MediaAttachmentResponse;
import iuh.fit.knowledgeservice.model.OcrStatus;
import iuh.fit.knowledgeservice.model.ContentStatus;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaMirrorService {

    private static final Pattern PDF_PAGE_ORIGIN = Pattern.compile("pdf-page-(\\d+)");

    private final MediaAssetRepository assetRepository;
    private final ContentMediaRepository contentMediaRepository;
    private final KnowledgeContentRepository contentRepository;
    private final KnowledgeContentVersionRepository versionRepository;
    private final ContentVersionMediaService versionMediaService;
    private final MediaLimits limits;
    private final SafeHttpFetcher fetcher;
    private final MediaUploader uploader;
    private final StorageServiceClient storageServiceClient;
    private final KnowledgeArticleAttachments articleAttachments;

    @Transactional
    public String uploadArticleImage(String tenantId, String contentId, MultipartFile file) throws IOException {
        var content = contentRepository.findByIdAndTenantId(contentId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found"));
        if (content.getStatus() == ContentStatus.ARCHIVED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Archived content cannot be edited");
        }
        if (file.isEmpty()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Image is empty");
        if (file.getSize() > limits.getMaxImageBytes()) {
            throw new ResponseStatusException(HttpStatus.PAYLOAD_TOO_LARGE, "Image is too large");
        }
        byte[] bytes = file.getBytes();
        String contentType = detectArticleImageType(bytes);
        MirroredMedia mirrored = mirrorBytes(tenantId, content.getSourceId(), bytes, contentType, "editor-upload");
        if (mirrored == null) {
            throw new ResponseStatusException(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "Unsupported image format");
        }
        String assetId = mirrored.getAssetId();
        if (contentMediaRepository.findByContentIdAndAsset_Id(contentId, assetId).isEmpty()) {
            contentMediaRepository.save(ContentMedia.builder()
                    .content(content)
                    .asset(assetRepository.getReferenceById(assetId))
                    .displayOrder(Integer.MAX_VALUE)
                    .build());
        }
        // Do not update any published snapshot until the article is published again.
        return KnowledgeApiPaths.mediaAsset(assetId);
    }

    static String detectArticleImageType(byte[] bytes) {
        String header = HexFormat.of().formatHex(bytes, 0, Math.min(12, bytes.length));
        if (header.startsWith("89504e470d0a1a0a")) return "image/png";
        if (header.startsWith("ffd8ff")) return "image/jpeg";
        if (header.startsWith("474946383761") || header.startsWith("474946383961")) return "image/gif";
        if (header.length() == 24 && header.startsWith("52494646") && header.endsWith("57454250")) return "image/webp";
        return null;
    }

    public MirroredMedia mirror(String tenantId, String sourceId, String remoteUrl)
            throws IOException, InterruptedException {
        SsrfGuard.assertPublicHttpUrl(remoteUrl);
        SafeHttpFetcher.FetchResult result = fetcher.fetch(remoteUrl);
        MirroredMedia mirrored = mirrorBytes(tenantId, sourceId, result.getBody(), result.getContentType(), remoteUrl);
        if (mirrored == null) {
            log.info("Từ chối mirror {} (source={}): content-type={} không được phép hoặc vượt kích thước",
                    remoteUrl, sourceId, result.getContentType());
        }
        return mirrored;
    }

    @Transactional
    public MirroredMedia mirrorBytes(String tenantId, String sourceId, byte[] bytes, String contentType,
            String originRef) {
        String normalizedType = contentType == null ? null : contentType.trim().toLowerCase(Locale.ROOT);
        if (!limits.isAllowedImageContentType(normalizedType)) {
            return null;
        }
        if (bytes == null || bytes.length == 0 || bytes.length > limits.getMaxImageBytes()) {
            return null;
        }

        String sha256 = sha256Hex(bytes);
        Optional<MediaAsset> existing = assetRepository.findByTenantIdAndSha256(tenantId, sha256);
        if (existing.isPresent()) {
            MediaAsset asset = existing.get();
            return new MirroredMedia(asset.getId(), asset.getPublicUrl());
        }

        String s3Key = "knowledge/" + tenantId + "/" + sha256 + extensionFor(normalizedType);
        PresignedUrlResponse presigned = storageServiceClient.getPresignedUrl(s3Key, normalizedType);
        uploader.putBytes(presigned.getUploadUrl(), bytes, normalizedType);

        MediaAsset asset = assetRepository.save(MediaAsset.builder()
                .tenantId(tenantId)
                .sha256(sha256)
                .s3Key(s3Key)
                .publicUrl(presigned.getFileUrl())
                .contentType(normalizedType)
                .byteSize(bytes.length)
                .originUrl(originRef)
                .build());

        log.info("Mirrored {} (source={}) -> {}", originRef, sourceId, asset.getPublicUrl());
        return new MirroredMedia(asset.getId(), asset.getPublicUrl());
    }

    @Transactional
    public void linkAssets(String contentId, List<String> assetIds) {
        if (assetIds.isEmpty()) {
            return;
        }
        var content = contentRepository.findById(contentId)
                .orElseThrow(() -> new IllegalArgumentException("Knowledge content not found: " + contentId));
        Map<String, MediaAsset> assetsById = new HashMap<>();
        assetRepository.findAllById(assetIds).forEach(asset -> assetsById.put(asset.getId(), asset));

        for (int index = 0; index < assetIds.size(); index++) {
            String assetId = assetIds.get(index);
            MediaAsset asset = assetsById.get(assetId);
            if (asset == null) {
                throw new IllegalArgumentException("Media asset not found: " + assetId);
            }
            if (!content.getTenantId().equals(asset.getTenantId())) {
                throw new IllegalArgumentException("Cannot link media asset across tenants");
            }

            Integer pageNumber = pdfPageNumber(asset.getOriginUrl());
            String sourceLocator = sourceLocator(pageNumber);
            int displayOrder = index;
            contentMediaRepository.findByContentIdAndAsset_Id(contentId, assetId)
                    .ifPresentOrElse(link -> updateLinkContext(link, pageNumber, displayOrder, sourceLocator),
                            () -> contentMediaRepository.save(ContentMedia.builder()
                                    .content(content)
                                    .asset(asset)
                                    .pageNumber(pageNumber)
                                    .displayOrder(displayOrder)
                                    .sourceLocator(sourceLocator)
                                    .build()));
        }
        if (content.getStatus() == ContentStatus.PUBLISHED) {
            versionRepository.findTopByContentIdOrderByCreatedAtDesc(contentId)
                    .ifPresent(version -> versionMediaService.replaceSnapshot(version, contentId));
        }
    }

    @Transactional(readOnly = true)
    public List<MediaAttachmentResponse> listAttachments(String contentId) {
        List<ContentMedia> links = contentMediaRepository.findByContentIdOrderByDisplayOrderAsc(contentId);
        if (links.isEmpty()) {
            return List.of();
        }
        return links.stream()
                .filter(link -> !KnowledgeArticleAttachments.isAttachment(link.getAsset()))
                .map(link -> attachmentResponse(link, link.getAsset()))
                .toList();
    }

    /**
     * Read media only after tenant ownership has been verified. Callers receive
     * binary data through the Knowledge API; storage URLs never leave this service.
     */
    @Transactional(readOnly = true)
    public MediaDownload downloadForTenant(String tenantId, String assetId) {
        MediaAsset asset = assetRepository.findByIdAndTenantId(assetId, tenantId)
                .filter(item -> !KnowledgeArticleAttachments.isAttachment(item))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Media asset not found"));
        return new MediaDownload(storageServiceClient.downloadFile(asset.getS3Key()), asset.getContentType());
    }

    private MediaAttachmentResponse attachmentResponse(ContentMedia link, MediaAsset asset) {
        Integer pageNumber = link.getPageNumber() != null ? link.getPageNumber() : pdfPageNumber(asset.getOriginUrl());
        return MediaAttachmentResponse.builder()
                        .id(asset.getId())
                        .fileName(fileName(asset, pageNumber))
                        .contentType(asset.getContentType())
                        .url(KnowledgeApiPaths.mediaAsset(asset.getId()))
                        .pageNumber(pageNumber)
                        .displayOrder(link.getDisplayOrder())
                        .sourceLocator(link.getSourceLocator())
                        .extractionStatus(asset.getOcrStatus().name())
                        .ocrText(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrText() : null)
                        .ocrConfidence(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrConfidence() : null)
                        .ocrLanguage(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrLanguage() : null)
                        .build();
    }

    private static void updateLinkContext(ContentMedia link, Integer pageNumber, int displayOrder, String sourceLocator) {
        link.setPageNumber(pageNumber);
        link.setDisplayOrder(displayOrder);
        link.setSourceLocator(sourceLocator);
    }

    private static Integer pdfPageNumber(String originUrl) {
        if (originUrl == null) {
            return null;
        }
        Matcher matcher = PDF_PAGE_ORIGIN.matcher(originUrl);
        return matcher.matches() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private static String sourceLocator(Integer pageNumber) {
        return pageNumber == null ? null : "pdf-page-" + pageNumber;
    }

    private static String fileName(MediaAsset asset, Integer pageNumber) {
        return pageNumber == null ? "knowledge-image" : "pdf-page-" + pageNumber + ".png";
    }

    @Transactional
    public void unlinkContentMedia(String contentId) {
        List<ContentMedia> links = contentMediaRepository.findByContentId(contentId);
        if (links.isEmpty()) {
            return;
        }
        List<String> assetIds = links.stream().map(link -> link.getAsset().getId()).distinct().toList();
        contentMediaRepository.deleteByContentId(contentId);
        for (String assetId : assetIds) {
            if (contentMediaRepository.countByAsset_Id(assetId) == 0) {
                deleteAssetPermanently(assetId);
            }
        }
    }

    private void deleteAssetPermanently(String assetId) {
        assetRepository.findById(assetId).ifPresent(asset -> {
            if (KnowledgeArticleAttachments.isAttachment(asset)) {
                articleAttachments.delete(asset);
            } else {
                storageServiceClient.deleteFile(asset.getS3Key());
            }
            assetRepository.delete(asset);
        });
    }

    private static String extensionFor(String contentType) {
        return switch (contentType) {
            case "image/png" -> ".png";
            case "image/jpeg" -> ".jpg";
            case "image/gif" -> ".gif";
            case "image/webp" -> ".webp";
            default -> "";
        };
    }

    static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
