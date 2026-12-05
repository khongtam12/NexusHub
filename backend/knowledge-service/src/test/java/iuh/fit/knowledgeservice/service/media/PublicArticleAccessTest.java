package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeContentVersion;
import iuh.fit.knowledgeservice.model.VersionTrigger;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class PublicArticleAccessTest {

    private final KnowledgeContentRepository contents = mock(KnowledgeContentRepository.class);
    private final KnowledgeContentVersionRepository versions = mock(KnowledgeContentVersionRepository.class);
    private final PublicArticleAccess access = new PublicArticleAccess(contents, versions);

    @Test
    void returnsPublishedSnapshotRatherThanEditableBody() {
        var article = KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC)
                .body("draft text with a new file").build();
        stubArticle(article);
        var version = KnowledgeContentVersion.builder().id("v1").bodySnapshot("published text").build();
        when(versions.findFirstByContentIdAndTriggerTypeAndStatusSnapshotOrderByCreatedAtDescIdDesc(
                "article", VersionTrigger.PUBLISH, ContentStatus.PUBLISHED)).thenReturn(Optional.of(version));

        var published = access.requirePublished("tenant", "article");

        assertSame(article, published.content());
        assertEquals("published text", published.publishedBody());
    }

    @Test
    void withoutPublishSnapshot_hasNoPublishedBody() {
        stubArticle(KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC).body("text").build());

        assertNull(access.requirePublished("tenant", "article").publishedBody());
    }

    @Test
    void hidesArticlesThatAreMissingDraftOrNotOnHelpCenter() {
        // The repository query already filters out drafts, other types and articles not on the Help Center.
        assertNotFound();
        verifyNoInteractions(versions);
    }

    @Test
    void hidesInternalArticles() {
        stubArticle(KnowledgeContent.builder().id("article").visibility(Visibility.INTERNAL).build());

        assertNotFound();
        verifyNoInteractions(versions);
    }

    @Test
    void hidesArticlesOutsideTheirEffectiveWindow() {
        stubArticle(KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC)
                .effectiveFrom(LocalDateTime.now().plusHours(1)).build());
        assertNotFound();

        stubArticle(KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC)
                .effectiveTo(LocalDateTime.now().minusMinutes(1)).build());
        assertNotFound();

        verifyNoInteractions(versions);
    }

    private void assertNotFound() {
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> access.requirePublished("tenant", "article")).getStatusCode().value());
    }

    private void stubArticle(KnowledgeContent article) {
        when(contents.findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                "article", "tenant", ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED))
                .thenReturn(Optional.of(article));
    }
}
