package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.KnowledgeSource;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * docs/knowledge-completion-plan.md GĐ7 (B1) -- bài import đã archive không bị sync ghi đè;
 * trước đây source auto-publish gọi updateContent lên bài archived -> 409 -> trang lỗi mãi.
 */
@ExtendWith(MockitoExtension.class)
class SourceContentUpserterArchivedTest {

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeContentService contentService;

    private KnowledgeSource source(boolean autoPublish) {
        return KnowledgeSource.builder().id("s1").tenantId("t1").autoPublish(autoPublish).build();
    }

    private KnowledgeContent archived() {
        return KnowledgeContent.builder()
                .id("c1").tenantId("t1").sourceId("s1").externalRef("https://x.y/a")
                .status(ContentStatus.ARCHIVED).title("Old").body("old").externalHash("old-hash")
                .build();
    }

    @Test
    void autoPublishSource_changedPageOfArchivedContent_isSkippedWithoutEditing() {
        KnowledgeContent content = archived();
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", "https://x.y/a"))
                .thenReturn(Optional.of(content));

        SourceContentUpserter.PageOutcome outcome = new SourceContentUpserter(contentRepository, contentService)
                .upsertPage("t1", "u1", source(true), "https://x.y/a", "New", "new body", false, "new-hash");

        assertEquals(SourceContentUpserter.PageOutcome.SKIPPED_ALREADY_PUBLISHED, outcome);
        verifyNoInteractions(contentService);
        verify(contentRepository, never()).save(any());
        assertEquals("old", content.getBody());
        assertEquals("old-hash", content.getExternalHash());
    }

    @Test
    void manualSource_changedPageOfArchivedContent_doesNotMarkPendingChange() {
        KnowledgeContent content = archived();
        when(contentRepository.findByTenantIdAndSourceIdAndExternalRef("t1", "s1", "https://x.y/a"))
                .thenReturn(Optional.of(content));

        new SourceContentUpserter(contentRepository, contentService)
                .upsertPage("t1", "u1", source(false), "https://x.y/a", "New", "new body", false, "new-hash");

        assertEquals(null, content.getPendingHash());
        verify(contentRepository, never()).save(any());
    }
}
