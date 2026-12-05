package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.model.QualityReason;
import iuh.fit.knowledgeservice.model.ReviewStatus;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SourceContentUpserterQualityFlagTest {

    private static final String REF = "https://x.y/a";

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeContentService contentService;

    private SourceContentUpserter upserter() {
        return new SourceContentUpserter(contentRepository, contentService);
    }

    private static KnowledgeSource source(boolean autoPublish) {
        return KnowledgeSource.builder().id("s1").tenantId("t1").autoPublish(autoPublish)
                .contentType(ContentType.PUBLIC_ARTICLE).build();
    }

    private static KnowledgeContent existing(ContentStatus status, QualityReason flag) {
        return KnowledgeContent.builder()
                .id("c1").tenantId("t1").sourceId("s1").externalRef(REF)
                .status(status).title("Old").body("old").externalHash("old-hash").qualityFlag(flag)
                .build();
    }

    @Test
    void flaggedNewPage_onAutoPublishSource_isSavedAsDraftAwaitingReview() {
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", REF)).thenReturn(Optional.empty());

        SourceContentUpserter.PageOutcome outcome = upserter().upsertPage("t1", "u1", source(true), REF,
                "Title", "short body", false, "h1", QualityReason.THIN_CONTENT);

        assertEquals(SourceContentUpserter.PageOutcome.CREATED, outcome);
        verifyNoInteractions(contentService);
        ArgumentCaptor<KnowledgeContent> saved = ArgumentCaptor.forClass(KnowledgeContent.class);
        verify(contentRepository).save(saved.capture());
        assertEquals(ContentStatus.DRAFT, saved.getValue().getStatus());
        assertEquals(ReviewStatus.PENDING_REVIEW, saved.getValue().getReviewStatus());
        assertEquals(QualityReason.THIN_CONTENT, saved.getValue().getQualityFlag());
    }

    @Test
    void unflaggedNewPage_onAutoPublishSource_isStillPublishedDirectly() {
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", REF)).thenReturn(Optional.empty());

        upserter().upsertPage("t1", "u1", source(true), REF, "Title", "body", false, "h1", null);

        verify(contentService).createAutoPublished(eq("t1"), eq("u1"), any(), eq(REF), eq("h1"), eq("Title"), eq("body"));
        verify(contentRepository, never()).save(any());
    }

    @Test
    void flaggedChange_toPublishedContent_onAutoPublishSource_doesNotOverwriteIt() {
        KnowledgeContent content = existing(ContentStatus.PUBLISHED, null);
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", REF)).thenReturn(Optional.of(content));

        SourceContentUpserter.PageOutcome outcome = upserter().upsertPage("t1", "u1", source(true), REF,
                "Log in", "Log in to continue", false, "new-hash", QualityReason.LOGIN_REQUIRED);

        assertEquals(SourceContentUpserter.PageOutcome.SKIPPED_ALREADY_PUBLISHED, outcome);
        verify(contentService, never()).updateContent(any(), any(), any(UpdateContentRequest.class), any());
        assertEquals("old", content.getBody());
        assertEquals("new-hash", content.getPendingHash());
    }

    @Test
    void draftThatRecovers_clearsItsQualityFlag() {
        KnowledgeContent content = existing(ContentStatus.DRAFT, QualityReason.THIN_CONTENT);
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", REF)).thenReturn(Optional.of(content));

        upserter().upsertPage("t1", "u1", source(false), REF, "Title", "a full article now", false, "new-hash", null);

        assertNull(content.getQualityFlag());
        assertEquals("a full article now", content.getBody());
    }

    @Test
    void draftThatDegrades_getsFlagged() {
        KnowledgeContent content = existing(ContentStatus.DRAFT, null);
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", REF)).thenReturn(Optional.of(content));

        upserter().upsertPage("t1", "u1", source(false), REF, "Title", "links", false, "new-hash",
                QualityReason.LINK_HEAVY);

        assertEquals(QualityReason.LINK_HEAVY, content.getQualityFlag());
    }
}
