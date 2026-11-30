package iuh.fit.knowledgeservice.service.media;

import feign.FeignException;
import iuh.fit.knowledgeservice.client.StorageServiceClient;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageReadRequest;
import iuh.fit.knowledgeservice.model.ConnectorKind;
import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.MediaAsset;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class KnowledgePreviewImages {
    private static final Set<String> IMAGE_TYPES = Set.of("image/png", "image/jpeg", "image/gif", "image/webp");
    private final KnowledgeContentRepository contents;
    private final KnowledgeSourceRepository sources;
    private final ContentMediaRepository media;
    private final StorageServiceClient storage;
    private final String internalToken;

    public KnowledgePreviewImages(KnowledgeContentRepository contents, KnowledgeSourceRepository sources, ContentMediaRepository media,
            StorageServiceClient storage, @Value("${storage.internal-token:}") String internalToken) {
        this.contents = contents;
        this.sources = sources;
        this.media = media;
        this.storage = storage;
        this.internalToken = internalToken;
    }

    @Transactional(readOnly = true)
    public Map<String, KnowledgeImageRead> readUrls(String tenantId, String contentId, List<String> assetIds) {
        validateAssetIds(assetIds);
        contents.findByIdAndTenantId(contentId, tenantId)
                .filter(content -> content.getSourceId() != null && !content.getSourceId().isBlank())
                .flatMap(content -> sources.findByIdAndTenantId(content.getSourceId(), tenantId))
                .filter(source -> source.getConnectorKind() == ConnectorKind.PDF_UPLOAD)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "PDF content not found"));
        var assets = media.findByContentIdAndAsset_TenantIdAndAsset_IdIn(contentId, tenantId, assetIds).stream()
                .map(ContentMedia::getAsset)
                .toList();
        return signImages(tenantId, assets);
    }

    static void validateAssetIds(List<String> assetIds) {
        if (assetIds == null || assetIds.isEmpty() || assetIds.size() > 25
                || assetIds.stream().anyMatch(id -> id == null
                        || !id.matches("(?i)[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid image request");
        }
    }

    Map<String, KnowledgeImageRead> signImages(String tenantId, List<MediaAsset> selected) {
        var assets = selected.stream().filter(asset -> tenantId.equals(asset.getTenantId())
                && asset.getContentType() != null && IMAGE_TYPES.contains(asset.getContentType())).toList();
        if (assets.isEmpty()) return Map.of();
        if (internalToken == null || internalToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Image storage is not configured");
        }
        Map<String, KnowledgeImageRead> signed;
        try {
            signed = storage.createKnowledgeImageReads(internalToken,
                    new KnowledgeImageReadRequest(tenantId, assets.stream().map(MediaAsset::getS3Key).distinct().toList()));
        } catch (FeignException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not prepare preview images");
        }
        var result = new HashMap<String, KnowledgeImageRead>();
        for (var asset : assets) {
            var link = signed.get(asset.getS3Key());
            if (link != null) result.put(asset.getId(), link);
        }
        return result;
    }
}
