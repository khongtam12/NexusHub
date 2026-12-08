package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.ContentSource;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentVersionRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeFolderRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeOutboxEventRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeSourceRepository;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeContentGapPromotionTest {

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

    @Test
    void draftFromGapSuggestionIsPublicAndUsableByFinOncePublished() {
        when(contentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        KnowledgeContentService service = new KnowledgeContentService(contentRepository, versionRepository,
                outboxRepository, mapper, sourceRepository, folderRepository, mediaMirrorService, versionMediaService,
                helpCenterViewsRepository, helpCenterFeedbackRepository, knowledgeTagService);

        service.createFromGapSuggestion("t1", "user-1", "Refund timing", "Body", null);

        ArgumentCaptor<KnowledgeContent> saved = ArgumentCaptor.forClass(KnowledgeContent.class);
        verify(contentRepository).save(saved.capture());
        KnowledgeContent content = saved.getValue();
        assertEquals(ContentType.PUBLIC_ARTICLE, content.getType());
        assertEquals(Visibility.PUBLIC, content.getVisibility());
        assertTrue(content.isFinEnabled());
        assertFalse(content.isCopilotEnabled());
        assertEquals(ContentStatus.DRAFT, content.getStatus());
        assertEquals(ContentSource.AGENT_ANSWER_PROMOTED, content.getSource());
    }
}
