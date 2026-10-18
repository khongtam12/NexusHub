package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.dto.response.PresignedUrlResponse;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.MediaAssetRepository;
import iuh.fit.knowledgeservice.service.SsrfGuard;
import iuh.fit.knowledgeservice.service.crawl.SafeHttpFetcher;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.StreamSupport;

import iuh.fit.knowledgeservice.dto.response.MediaAttachmentResponse;
import iuh.fit.knowledgeservice.model.OcrStatus;

@Slf4j
@Service
@RequiredArgsConstructor
public class MediaMirrorService {

    private static final Pattern PDF_PAGE_ORIGIN = Pattern.compile("pdf-page-(\\d+)");

    private final MediaAssetRepository assetRepository;
    private final ContentMediaRepository contentMediaRepository;
    private final KnowledgeContentRepository contentRepository;
    private final MediaLimits limits;
    private final SafeHttpFetcher fetcher;
    private final MediaUploader uploader;
    private final StorageServiceClient storageServiceClient;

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
        for (String assetId : assetIds) {
            if (!contentMediaRepository.existsByContentIdAndAssetId(contentId, assetId)) {
                contentMediaRepository.save(ContentMedia.builder()
                        // getReferenceById -- chi can khoa ngoai de ghi, khong nap ca content.
                        .content(contentRepository.getReferenceById(contentId))
                        .assetId(assetId)
                        .build());
            }
        }
    }

    @Transactional(readOnly = true)
    public List<MediaAttachmentResponse> listAttachments(String contentId) {
        List<String> assetIds = contentMediaRepository.findByContentId(contentId).stream()
                .map(ContentMedia::getAssetId)
                .distinct()
                .toList();
        if (assetIds.isEmpty()) {
            return List.of();
        }
        return StreamSupport.stream(assetRepository.findAllById(assetIds).spliterator(), false)
                .map(asset -> MediaAttachmentResponse.builder()
                        .id(asset.getId())
                        .fileName(fileName(asset))
                        .contentType(asset.getContentType())
                        .url(asset.getPublicUrl())
                        .pageNumber(pdfPageNumber(asset.getOriginUrl()))
                        .extractionStatus(asset.getOcrStatus().name())
                        .ocrText(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrText() : null)
                        .ocrConfidence(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrConfidence() : null)
                        .ocrLanguage(asset.getOcrStatus() == OcrStatus.COMPLETED ? asset.getOcrLanguage() : null)
                        .build())
                .toList();
    }

    private static Integer pdfPageNumber(String originUrl) {
        if (originUrl == null) {
            return null;
        }
        Matcher matcher = PDF_PAGE_ORIGIN.matcher(originUrl);
        return matcher.matches() ? Integer.valueOf(matcher.group(1)) : null;
    }

    private static String fileName(MediaAsset asset) {
        Integer pageNumber = pdfPageNumber(asset.getOriginUrl());
        return pageNumber == null ? "knowledge-image" : "pdf-page-" + pageNumber + ".png";
    }

    @Transactional
    public void unlinkContentMedia(String contentId) {
        List<ContentMedia> links = contentMediaRepository.findByContentId(contentId);
        if (links.isEmpty()) {
            return;
        }
        List<String> assetIds = links.stream().map(ContentMedia::getAssetId).distinct().toList();
        contentMediaRepository.deleteByContentId(contentId);
        for (String assetId : assetIds) {
            if (contentMediaRepository.countByAssetId(assetId) == 0) {
                deleteAssetPermanently(assetId);
            }
        }
    }

    private void deleteAssetPermanently(String assetId) {
        assetRepository.findById(assetId).ifPresent(asset -> {
            storageServiceClient.deleteFile(asset.getS3Key());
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

    private static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 không khả dụng", e);
        }
    }
}
