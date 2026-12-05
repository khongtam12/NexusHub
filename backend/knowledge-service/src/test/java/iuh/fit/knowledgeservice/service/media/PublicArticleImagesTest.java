package iuh.fit.knowledgeservice.service.media;

import iuh.fit.knowledgeservice.client.StorageServiceClient.KnowledgeImageRead;
import iuh.fit.knowledgeservice.model.*;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionMediaRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PublicArticleImagesTest {
    private static final String LIVE = "4714cf3e-35ff-4a3b-a868-379d9b306129";
    private static final String DRAFT = "e6d82f72-d439-40ea-b826-6243c3db5d17";
    private static final String FOREIGN = "373e2e3c-e838-4e8b-94ba-957ba59f5cc5";
    private final KnowledgeContentRepository contents = mock(KnowledgeContentRepository.class);
    private final KnowledgeContentVersionRepository versions = mock(KnowledgeContentVersionRepository.class);
    private final KnowledgeContentVersionMediaRepository versionMedia = mock(KnowledgeContentVersionMediaRepository.class);
    private final KnowledgePreviewImages signer = mock(KnowledgePreviewImages.class);
    private final PublicArticleImages images =
            new PublicArticleImages(new PublicArticleAccess(contents, versions), versionMedia, signer);

    @Test
    void signsOnlyImagesReferencedByPublishedSnapshotAndOwnedByTenant() {
        var article = KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC)
                .body(ref(DRAFT)).build();
        stubArticle(article);
        var live = MediaAsset.builder().id(LIVE).tenantId("tenant").build();
        var draft = MediaAsset.builder().id(DRAFT).tenantId("tenant").build();
        var foreign = MediaAsset.builder().id(FOREIGN).tenantId("other").build();
        when(versions.findFirstByContentIdAndTriggerTypeAndStatusSnapshotOrderByCreatedAtDescIdDesc(
                "article", VersionTrigger.PUBLISH, ContentStatus.PUBLISHED)).thenReturn(Optional.of(
                KnowledgeContentVersion.builder().id("v1").bodySnapshot(ref(LIVE) + "\n" + ref(FOREIGN)).build()));
        when(versionMedia.findByVersionIdOrderByDisplayOrderAsc("v1")).thenReturn(List.of(
                row(live), row(draft), row(foreign)));
        var result = Map.of(LIVE, new KnowledgeImageRead("https://test.invalid/image.png", Instant.now()));
        when(signer.signImages("tenant", List.of(live))).thenReturn(result);

        assertEquals(result, images.readUrls("tenant", "article", List.of(LIVE, DRAFT, FOREIGN)));
        verify(signer).signImages("tenant", List.of(live));
        verifyNoMoreInteractions(signer);
    }

    @Test
    void doesNotSignForMissingInternalOrExpiredArticles() {
        assertNotFound("other");
        stubArticle(KnowledgeContent.builder().visibility(Visibility.INTERNAL).build());
        assertNotFound("tenant");
        stubArticle(KnowledgeContent.builder().visibility(Visibility.PUBLIC)
                .effectiveTo(LocalDateTime.now().minusMinutes(1)).build());
        assertNotFound("tenant");
        verifyNoInteractions(versions, versionMedia, signer);
    }

    @Test
    void withoutPublishSnapshotNeverFallsBackToCurrentArticleBody() {
        stubArticle(KnowledgeContent.builder().id("article").visibility(Visibility.PUBLIC).body(ref(LIVE)).build());
        assertTrue(images.readUrls("tenant", "article", List.of(LIVE)).isEmpty());
        verifyNoInteractions(versionMedia, signer);
    }

    private void assertNotFound(String tenant) {
        assertEquals(404, assertThrows(ResponseStatusException.class,
                () -> images.readUrls(tenant, "article", List.of(LIVE))).getStatusCode().value());
    }

    private void stubArticle(KnowledgeContent article) {
        when(contents.findByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                "article", "tenant", ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)).thenReturn(Optional.of(article));
    }

    private static KnowledgeContentVersionMedia row(MediaAsset asset) {
        return KnowledgeContentVersionMedia.builder().asset(asset).build();
    }

    private static String ref(String id) {
        return "![](/api/v1/knowledge/media/" + id + ")";
    }
}
