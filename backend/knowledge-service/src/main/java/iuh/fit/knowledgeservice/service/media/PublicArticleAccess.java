package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;

/**
 * The single rule deciding whether anonymous Help Center visitors may reach an article and the private
 * files it references (images, attachments, original upload). Keep every public file endpoint on this
 * class so the rule cannot drift between them.
 */
@Service
@RequiredArgsConstructor
public class PublicArticleAccess {

    private final KnowledgeContentRepository contents;
    private final KnowledgeContentVersionRepository versions;

    /**
     * @param version latest publish snapshot, or {@code null} when none exists. Files must be checked
     *                against this immutable published text, never against the editable current body.
     */
    public record PublishedArticle(KnowledgeContent content, KnowledgeContentVersion version) {
        public String publishedBody() {
            return version == null ? null : version.getBodySnapshot();
        }
    }

    /**
     * @throws ResponseStatusException 404 unless the article is a published, public, Help Center-enabled
     *                                 article within its effective window
     */
    @Transactional(readOnly = true)
    public PublishedArticle requirePublished(String tenantId, String contentId) {
        var now = LocalDateTime.now();
        var content = contents.findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                contentId, tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .filter(article -> article.getVisibility() == Visibility.PUBLIC
                        && (article.getEffectiveFrom() == null || !article.getEffectiveFrom().isAfter(now))
                        && (article.getEffectiveTo() == null || article.getEffectiveTo().isAfter(now)))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Article not found"));
        var version = versions.findFirstByContentIdAndTriggerTypeAndStatusSnapshotOrderByCreatedAtDescIdDesc(
                content.getId(), VersionTrigger.PUBLISH, ContentStatus.PUBLISHED).orElse(null);
        return new PublishedArticle(content, version);
    }
}
