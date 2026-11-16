package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.CreateGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.request.MergeGapSuggestionRequest;
import iuh.fit.knowledgeservice.dto.response.ContentResponse;
import iuh.fit.knowledgeservice.dto.response.GapSuggestionResponse;
import iuh.fit.knowledgeservice.model.AuthorityLevel;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.GapSuggestionStatus;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.model.Visibility;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DataJpaTest
@ActiveProfiles("test")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(KnowledgeGapSuggestionService.class)
class KnowledgeGapSuggestionServiceTest {

    private static final String TENANT = "tenant-1";

    @Autowired
    private KnowledgeGapSuggestionService service;
    @Autowired
    private KnowledgeContentRepository contentRepository;

    @MockitoBean
    private KnowledgeContentService contentService;

    private GapSuggestionResponse createSuggestion(String topic, int impact) {
        CreateGapSuggestionRequest request = new CreateGapSuggestionRequest();
        request.setSuggestedTopic(topic);
        request.setSampleQueries(List.of("how do i " + topic, "where is " + topic));
        request.setImpactScore(impact);
        return service.createSuggestion(TENANT, request);
    }

    private KnowledgeContent persistContent() {
        return contentRepository.save(KnowledgeContent.builder()
                .tenantId(TENANT)
                .type(ContentType.PUBLIC_ARTICLE)
                .title("Draft from gap")
                .body("body")
                .visibility(Visibility.PUBLIC)
                .authorityLevel(AuthorityLevel.OFFICIAL_POLICY)
                .authorId("user-1")
                .build());
    }

    @Test
    void createSuggestion_startsAsNewWithoutPromotedContent() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);

        assertEquals(GapSuggestionStatus.NEW, created.getStatus());
        assertNull(created.getPromotedContentId());
        assertEquals(List.of("how do i refunds", "where is refunds"), created.getSampleQueries());
    }

    @Test
    void listSuggestions_ordersByImpactScoreDesc() {
        createSuggestion("low", 1);
        createSuggestion("high", 9);

        List<GapSuggestionResponse> found = service.listSuggestions(TENANT, GapSuggestionStatus.NEW);

        assertEquals(2, found.size());
        assertEquals("high", found.get(0).getSuggestedTopic());
    }

    @Test
    void createSuggestion_derivesImpactFromQuestionCount() {
        CreateGapSuggestionRequest request = new CreateGapSuggestionRequest();
        request.setSuggestedTopic("Refund timing");
        request.setSampleQueries(List.of("When is my refund?", "when is my refund? ", ""));
        request.setQuestionCount(20);
        request.setConversationIds(List.of("c1", "c2", "c1"));

        GapSuggestionResponse created = service.createSuggestion(TENANT, request);

        assertEquals(20, created.getQuestionCount());
        assertEquals(GapImpactScore.base(20), created.getImpactScore());
        assertEquals(List.of("When is my refund?"), created.getSampleQueries());
        assertEquals(List.of("c1", "c2"), created.getConversationIds());
    }

    @Test
    void mergeSuggestion_addsQuestionsAndRaisesImpact() {
        GapSuggestionResponse created = createSuggestion("refunds", 2);

        GapSuggestionResponse merged = service.mergeSuggestion(TENANT, created.getId(),
                MergeGapSuggestionRequest.builder()
                        .sampleQueries(List.of("refund still missing", "where is refunds"))
                        .conversationIds(List.of("c9"))
                        .questionCount(3)
                        .build());

        assertEquals(5, merged.getQuestionCount());
        assertEquals(GapImpactScore.base(5), merged.getImpactScore());
        assertEquals(List.of("refund still missing", "where is refunds", "how do i refunds"),
                merged.getSampleQueries());
        assertEquals(List.of("c9"), merged.getConversationIds());
    }

    @Test
    void mergeSuggestion_rejectsDismissedSuggestion() {
        GapSuggestionResponse created = createSuggestion("refunds", 2);
        service.dismissSuggestion(TENANT, created.getId());

        assertThrows(ResponseStatusException.class, () -> service.mergeSuggestion(TENANT, created.getId(),
                MergeGapSuggestionRequest.builder().sampleQueries(List.of("x")).build()));
    }

    @Test
    void listSuggestions_withoutStatusReturnsEveryStatus() {
        createSuggestion("kept", 3);
        GapSuggestionResponse dismissed = createSuggestion("dropped", 7);
        service.dismissSuggestion(TENANT, dismissed.getId());

        List<GapSuggestionResponse> found = service.listSuggestions(TENANT, null);

        assertEquals(2, found.size());
        assertEquals(GapSuggestionStatus.DISMISSED, found.get(0).getStatus());
        assertEquals(GapSuggestionStatus.NEW, found.get(1).getStatus());
    }

    @Test
    void dismissSuggestion_marksDismissedAndLeavesPromotedContentNull() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);

        GapSuggestionResponse dismissed = service.dismissSuggestion(TENANT, created.getId());

        assertEquals(GapSuggestionStatus.DISMISSED, dismissed.getStatus());
        assertNull(dismissed.getPromotedContentId());
    }

    @Test
    void promoteSuggestion_linksTheCreatedContentBackToTheSuggestion() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);
        KnowledgeContent content = persistContent();
        when(contentService.createFromGapSuggestion(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(ContentResponse.builder().id(content.getId()).build());

        GapSuggestionResponse promoted = service.promoteSuggestion(TENANT, "user-1", created.getId(), null);

        assertEquals(GapSuggestionStatus.PROMOTED, promoted.getStatus());
        assertEquals(content.getId(), promoted.getPromotedContentId());
    }

    @Test
    void promoteSuggestion_readBackAfterPromotionStillCarriesThePromotedContentId() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);
        KnowledgeContent content = persistContent();
        when(contentService.createFromGapSuggestion(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(ContentResponse.builder().id(content.getId()).build());
        service.promoteSuggestion(TENANT, "user-1", created.getId(), null);

        GapSuggestionResponse reloaded = service.listSuggestions(TENANT, GapSuggestionStatus.PROMOTED).get(0);

        assertEquals(content.getId(), reloaded.getPromotedContentId());
    }

    @Test
    void promoteSuggestion_rejectsAlreadyPromotedSuggestion() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);
        KnowledgeContent content = persistContent();
        when(contentService.createFromGapSuggestion(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(ContentResponse.builder().id(content.getId()).build());
        service.promoteSuggestion(TENANT, "user-1", created.getId(), null);

        assertThrows(ResponseStatusException.class,
                () -> service.promoteSuggestion(TENANT, "user-1", created.getId(), null));
    }

    @Test
    void promoteSuggestion_passesTheChosenFolderToContentCreation() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);
        KnowledgeContent content = persistContent();
        when(contentService.createFromGapSuggestion(anyString(), anyString(), anyString(), anyString(), any()))
                .thenReturn(ContentResponse.builder().id(content.getId()).build());

        service.promoteSuggestion(TENANT, "user-1", created.getId(), "folder-9");

        verify(contentService).createFromGapSuggestion(eq(TENANT), eq("user-1"), eq("refunds"), anyString(),
                eq("folder-9"));
    }

    @Test
    void bulkDismiss_onlyDismissesNewSuggestionsOfTheTenant() {
        GapSuggestionResponse first = createSuggestion("a", 1);
        GapSuggestionResponse second = createSuggestion("b", 1);
        GapSuggestionResponse alreadyDismissed = createSuggestion("c", 1);
        service.dismissSuggestion(TENANT, alreadyDismissed.getId());

        int count = service.bulkDismiss(TENANT,
                List.of(first.getId(), second.getId(), alreadyDismissed.getId(), "unknown"));

        assertEquals(2, count);
        assertEquals(0, service.countSuggestions(TENANT, GapSuggestionStatus.NEW));
        assertEquals(0, service.bulkDismiss("other-tenant", List.of(first.getId())));
    }

    @Test
    void restoreSuggestion_movesDismissedBackToNew() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);
        service.dismissSuggestion(TENANT, created.getId());

        GapSuggestionResponse restored = service.restoreSuggestion(TENANT, created.getId());

        assertEquals(GapSuggestionStatus.NEW, restored.getStatus());
        assertEquals(1, service.countSuggestions(TENANT, null));
    }

    @Test
    void restoreSuggestion_rejectsSuggestionThatIsNotDismissed() {
        GapSuggestionResponse created = createSuggestion("refunds", 5);

        assertThrows(ResponseStatusException.class, () -> service.restoreSuggestion(TENANT, created.getId()));
    }
}
