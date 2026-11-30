package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersionMedia;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

@Service
@RequiredArgsConstructor
public class PublicArticleImages {
    private static final Pattern IMAGE_REFERENCE = Pattern.compile(
            "!\\[[^\\]\\r\\n]*]\\(/api/v1/knowledge/media/([0-9a-fA-F-]{36})\\)");
    private final KnowledgeContentRepository contents;
    private final KnowledgeContentVersionRepository versions;
    private final KnowledgeContentVersionMediaRepository versionMedia;
    private final KnowledgePreviewImages signer;

    @Transactional(readOnly = true)
    public Map<String, KnowledgeImageRead> readUrls(String tenantId, String contentId, List<String> assetIds) {
        KnowledgePreviewImages.validateAssetIds(assetIds);
        var now = LocalDateTime.now();
        var content = contents.findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                contentId, tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .filter(article -> article.getVisibility() == Visibility.PUBLIC
                        && (article.getEffectiveFrom() == null || !article.getEffectiveFrom().isAfter(now))
                        && (article.getEffectiveTo() == null || article.getEffectiveTo().isAfter(now)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Article not found"));
        var version = versions.findFirstByContentIdAndTriggerTypeAndStatusSnapshotOrderByCreatedAtDescIdDesc(
                content.getId(), VersionTrigger.PUBLISH, ContentStatus.PUBLISHED).orElse(null);
        if (version == null || version.getBodySnapshot() == null) return Map.of();

        // A link row alone is not enough: the immutable published text must reference the image.
        var requested = new HashSet<>(assetIds);
        var published = new HashSet<String>();
        var matcher = IMAGE_REFERENCE.matcher(version.getBodySnapshot());
        while (matcher.find()) {
            if (requested.contains(matcher.group(1))) published.add(matcher.group(1));
        }
        if (published.isEmpty()) return Map.of();
        var assets = versionMedia.findByVersionIdOrderByDisplayOrderAsc(version.getId()).stream()
                .map(KnowledgeContentVersionMedia::getAsset)
                .filter(asset -> published.contains(asset.getId()) && tenantId.equals(asset.getTenantId()))
                .toList();
        return signer.signImages(tenantId, assets);
    }
}
