package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeContentServiceMediaLifecycleTest {

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private KnowledgeContentVersionRepository versionRepository;
    @Mock
    private KnowledgeOutboxEventRepository outboxRepository;
    @Mock
    private KnowledgeMapper mapper;
    @Mock
    private KnowledgeSourceRepository sourceRepository;
    @Mock
    private KnowledgeFolderRepository folderRepository;
    @Mock
    private MediaMirrorService mediaMirrorService;
    @Mock
    private ContentVersionMediaService versionMediaService;
    @Mock
    private HelpCenterArticleDailyViewsRepository helpCenterViewsRepository;
    @Mock
    private HelpCenterArticleFeedbackRepository helpCenterFeedbackRepository;
    @Mock
    private KnowledgeTagService knowledgeTagService;

    private KnowledgeContentService service() {
        return new KnowledgeContentService(contentRepository, versionRepository, outboxRepository, mapper,
                sourceRepository, folderRepository, mediaMirrorService, versionMediaService,
                helpCenterViewsRepository, helpCenterFeedbackRepository, knowledgeTagService);
    }

    private static KnowledgeContent content(ContentStatus status) {
        return KnowledgeContent.builder()
                .id("c1").tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE).title("Title").body("Body")
                .status(status)
                .build();
    }

    @Test
    void deleteContent_unlinksMediaBeforeDeletingTheContent() {
        KnowledgeContent existing = content(ContentStatus.PUBLISHED);
        when(contentRepository.findByIdAndTenantId("c1", "t1")).thenReturn(Optional.of(existing));

        service().deleteContent("t1", "c1");

        verify(mediaMirrorService).unlinkContentMedia("c1");
        verify(contentRepository).delete(existing);
    }

    @Test
    void deleteContent_removesHelpCenterViewsAndFeedback() {
        KnowledgeContent existing = content(ContentStatus.PUBLISHED);
        when(contentRepository.findByIdAndTenantId("c1", "t1")).thenReturn(Optional.of(existing));

        service().deleteContent("t1", "c1");

        verify(helpCenterViewsRepository).deleteByContentId("c1");
        verify(helpCenterFeedbackRepository).deleteByContentId("c1");
    }

    @Test
    void archiveContent_neverTouchesMedia() {
        KnowledgeContent existing = content(ContentStatus.PUBLISHED);
        when(contentRepository.findByIdAndTenantId("c1", "t1")).thenReturn(Optional.of(existing));
        when(contentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(mapper.toContentResponse(any())).thenReturn(null);

        service().archiveContent("t1", "c1");

        verifyNoInteractions(mediaMirrorService);
    }
}
