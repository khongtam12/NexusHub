package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.UpdateContentRequest;
import iuh.fit.knowledgeservice.mapper.KnowledgeMapper;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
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
import iuh.fit.knowledgeservice.service.media.MediaMirrorService;
import iuh.fit.knowledgeservice.service.media.ContentVersionMediaService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class KnowledgeContentHelpCenterStampTest {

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

    private KnowledgeContent article(boolean helpcenterEnabled) {
        return KnowledgeContent.builder()
                .id("c1").tenantId("t1")
                .type(ContentType.PUBLIC_ARTICLE)
                .title("Title").body("Body")
                .status(ContentStatus.DRAFT)
                .visibility(Visibility.PUBLIC)
                .authorityLevel(AuthorityLevel.PRODUCT_DOC)
                .helpcenterEnabled(helpcenterEnabled)
                .authorId("author-1")
                .build();
    }

    private void stub(KnowledgeContent content) {
        when(contentRepository.findByIdAndTenantId("c1", "t1")).thenReturn(Optional.of(content));
        when(contentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void turningOn_stampsUserAndTime() {
        KnowledgeContent content = article(false);
        stub(content);

        service().updateContent("t1", "c1",
                UpdateContentRequest.builder().helpcenterEnabled(true).build(), "user-1");

        assertTrue(content.isHelpcenterEnabled());
        assertEquals("user-1", content.getHelpcenterEnabledBy());
        assertNotNull(content.getHelpcenterEnabledAt());
    }

    @Test
    void turningOnAgainWhileAlreadyOn_keepsOriginalStamp() {
        KnowledgeContent content = article(true);
        LocalDateTime originalTime = LocalDateTime.now().minusDays(3);
        content.setHelpcenterEnabledBy("user-first");
        content.setHelpcenterEnabledAt(originalTime);
        stub(content);

        service().updateContent("t1", "c1",
                UpdateContentRequest.builder().helpcenterEnabled(true).build(), "user-second");

        assertEquals("user-first", content.getHelpcenterEnabledBy());
        assertEquals(originalTime, content.getHelpcenterEnabledAt());
    }

    @Test
    void turningOff_clearsStamp() {
        KnowledgeContent content = article(true);
        content.setHelpcenterEnabledBy("user-first");
        content.setHelpcenterEnabledAt(LocalDateTime.now().minusDays(1));
        stub(content);

        service().updateContent("t1", "c1",
                UpdateContentRequest.builder().helpcenterEnabled(false).build(), "user-second");

        assertFalse(content.isHelpcenterEnabled());
        assertNull(content.getHelpcenterEnabledBy());
        assertNull(content.getHelpcenterEnabledAt());
    }

    @Test
    void unrelatedUpdate_doesNotTouchStamp() {
        KnowledgeContent content = article(true);
        LocalDateTime originalTime = LocalDateTime.now().minusDays(2);
        content.setHelpcenterEnabledBy("user-first");
        content.setHelpcenterEnabledAt(originalTime);
        stub(content);

        service().updateContent("t1", "c1",
                UpdateContentRequest.builder().title("New title").build(), "user-second");

        assertEquals("user-first", content.getHelpcenterEnabledBy());
        assertEquals(originalTime, content.getHelpcenterEnabledAt());
    }
}
