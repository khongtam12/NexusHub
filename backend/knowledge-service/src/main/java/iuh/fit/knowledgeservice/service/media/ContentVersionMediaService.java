package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.ContentMedia;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersionMedia;
import iuh.fit.knowledgeservice.repository.ContentMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ContentVersionMediaService {
    private final ContentMediaRepository contentMediaRepository;
    private final KnowledgeContentVersionMediaRepository versionMediaRepository;

    /** Persist the exact visual context visible when a content version is created. */
    @Transactional
    public void snapshot(KnowledgeContentVersion version, String contentId) {
        replaceSnapshot(version, contentId);
    }

    /**
     * Replace a snapshot when media arrives immediately after a connector has
     * created its published content version (for example PDF image extraction).
     */
    @Transactional
    public void replaceSnapshot(KnowledgeContentVersion version, String contentId) {
        versionMediaRepository.deleteByVersionId(version.getId());
        List<KnowledgeContentVersionMedia> snapshot = contentMediaRepository
                .findByContentIdOrderByDisplayOrderAsc(contentId).stream()
                .map(link -> fromLink(version, link))
                .toList();
        if (!snapshot.isEmpty()) {
            versionMediaRepository.saveAll(snapshot);
        }
    }

    /** Replace current media links with the immutable links stored for a version. */
    @Transactional
    public void restore(KnowledgeContent content, KnowledgeContentVersion version) {
        List<KnowledgeContentVersionMedia> snapshot = versionMediaRepository
                .findByVersionIdOrderByDisplayOrderAsc(version.getId());
        contentMediaRepository.deleteByContentId(content.getId());
        if (snapshot.isEmpty()) {
            return;
        }
        contentMediaRepository.saveAll(snapshot.stream()
                .map(item -> ContentMedia.builder()
                        .content(content)
                        .asset(item.getAsset())
                        .pageNumber(item.getPageNumber())
                        .displayOrder(item.getDisplayOrder())
                        .sourceLocator(item.getSourceLocator())
                        .build())
                .toList());
    }

    private static KnowledgeContentVersionMedia fromLink(KnowledgeContentVersion version, ContentMedia link) {
        return KnowledgeContentVersionMedia.builder()
                .version(version)
                .asset(link.getAsset())
                .pageNumber(link.getPageNumber())
                .displayOrder(link.getDisplayOrder())
                .sourceLocator(link.getSourceLocator())
                .build();
    }
}
