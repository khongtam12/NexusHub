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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ContentVersionMediaService {
    private final ContentMediaRepository contentMediaRepository;
    private final KnowledgeContentVersionMediaRepository versionMediaRepository;

    @Transactional
    public void snapshot(KnowledgeContentVersion version, String contentId) {
        replaceSnapshot(version, contentId);
    }

    @Transactional
    public void replaceSnapshot(KnowledgeContentVersion version, String contentId) {
        versionMediaRepository.deleteByVersionId(version.getId());
        versionMediaRepository.flush();
        List<KnowledgeContentVersionMedia> snapshot = contentMediaRepository
                .findByContentIdOrderByDisplayOrderAsc(contentId).stream()
                .map(link -> fromLink(version, link))
                .collect(Collectors.collectingAndThen(
                        Collectors.toMap(
                                item -> item.getAsset().getId(),
                                Function.identity(),
                                (first, ignored) -> first,
                                LinkedHashMap::new),
                        items -> List.copyOf(items.values())));
        if (!snapshot.isEmpty()) {
            versionMediaRepository.saveAll(snapshot);
        }
    }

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
