package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.HelpCenterFeedbackRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterAnalyticsResponse;
import iuh.fit.knowledgeservice.dto.response.HelpCenterArticleFeedbackResponse;
import iuh.fit.knowledgeservice.dto.response.HelpCenterArticleStatsResponse;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.HelpCenterArticleFeedback;
import iuh.fit.knowledgeservice.model.HelpCenterFeedbackReason;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HelpCenterEngagementServiceTest {
    private static final String TENANT = "t1";
    private static final String VISITOR = "3f6c1d2e-8a9b-4c5d-9e0f-112233445566";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-11-18T10:00:00Z"), ZoneOffset.UTC);

    @Mock
    private KnowledgeContentRepository contentRepository;
    @Mock
    private HelpCenterArticleDailyViewsRepository viewsRepository;
    @Mock
    private HelpCenterArticleFeedbackRepository feedbackRepository;
    @Mock
    private HelpCenterViewCounter viewCounter;

    private HelpCenterEngagementService service() {
        return new HelpCenterEngagementService(contentRepository, viewsRepository, feedbackRepository,
                viewCounter, CLOCK);
    }

    private void articleIsLive(String id, boolean live) {
        when(contentRepository.existsByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                id, TENANT, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)).thenReturn(live);
    }

    @Test
    void recordView_liveArticle_incrementsCounter() {
        articleIsLive("c1", true);
        service().recordView(TENANT, "c1");
        verify(viewCounter).increment(TENANT, "c1");
    }

    @Test
    void recordView_notLive_404AndNoCount() {
        articleIsLive("c1", false);
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> service().recordView(TENANT, "c1"));
        assertEquals(HttpStatus.NOT_FOUND, ex.getStatusCode());
        verifyNoInteractions(viewCounter);
    }

    @Test
    void submitFeedback_invalidInput_400BeforeTouchingDb() {
        HelpCenterEngagementService service = service();
        assertThrows(ResponseStatusException.class, () -> service.submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).build()));
        assertThrows(ResponseStatusException.class, () -> service.submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId("short").helpful(true).build()));
        assertThrows(ResponseStatusException.class, () -> service.submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId("<script>alert(1)</script>").helpful(true).build()));
        verifyNoInteractions(contentRepository, feedbackRepository);
    }

    @Test
    void submitFeedback_firstVote_insertsRow() {
        articleIsLive("c1", true);
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.empty());

        service().submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).helpful(true).build());

        ArgumentCaptor<HelpCenterArticleFeedback> saved = ArgumentCaptor.forClass(HelpCenterArticleFeedback.class);
        verify(feedbackRepository).saveAndFlush(saved.capture());
        assertEquals(TENANT, saved.getValue().getTenantId());
        assertEquals("c1", saved.getValue().getContentId());
        assertEquals(VISITOR, saved.getValue().getVisitorId());
        assertTrue(saved.getValue().getHelpful());
        assertEquals(LocalDateTime.of(2026, 11, 18, 10, 0), saved.getValue().getUpdatedAt());
    }

    @Test
    void submitFeedback_sameVoteAgain_noWrite() {
        articleIsLive("c1", true);
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.of(
                HelpCenterArticleFeedback.builder().id("f1").contentId("c1").visitorId(VISITOR).helpful(true).build()));

        service().submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).helpful(true).build());

        verify(feedbackRepository, never()).saveAndFlush(any());
    }

    @Test
    void submitFeedback_changedVote_updatesExistingRow() {
        articleIsLive("c1", true);
        HelpCenterArticleFeedback existing = HelpCenterArticleFeedback.builder()
                .id("f1").contentId("c1").visitorId(VISITOR).helpful(true)
                .createdAt(LocalDateTime.of(2026, 11, 1, 0, 0)).build();
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.of(existing));

        service().submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).helpful(false).build());

        verify(feedbackRepository).saveAndFlush(existing);
        assertFalse(existing.getHelpful());
        assertEquals(LocalDateTime.of(2026, 11, 1, 0, 0), existing.getCreatedAt());
    }

    @Test
    void submitFeedback_notHelpfulWithReasonAndComment_storesThem() {
        articleIsLive("c1", true);
        HelpCenterArticleFeedback existing = HelpCenterArticleFeedback.builder()
                .id("f1").contentId("c1").visitorId(VISITOR).helpful(false).build();
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.of(existing));

        service().submitFeedback(TENANT, "c1", HelpCenterFeedbackRequest.builder()
                .visitorId(VISITOR).helpful(false).reason("outdated").comment("  Prices changed last month  ").build());

        verify(feedbackRepository).saveAndFlush(existing);
        assertEquals(HelpCenterFeedbackReason.OUTDATED, existing.getReason());
        assertEquals("Prices changed last month", existing.getComment());
    }

    @Test
    void submitFeedback_switchToHelpful_clearsReasonAndComment() {
        articleIsLive("c1", true);
        HelpCenterArticleFeedback existing = HelpCenterArticleFeedback.builder()
                .id("f1").contentId("c1").visitorId(VISITOR).helpful(false)
                .reason(HelpCenterFeedbackReason.UNCLEAR).comment("Confusing").build();
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.of(existing));

        service().submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).helpful(true).build());

        assertTrue(existing.getHelpful());
        assertNull(existing.getReason());
        assertNull(existing.getComment());
    }

    @Test
    void submitFeedback_notHelpfulAgainWithoutDetails_keepsExistingReason() {
        articleIsLive("c1", true);
        HelpCenterArticleFeedback existing = HelpCenterArticleFeedback.builder()
                .id("f1").contentId("c1").visitorId(VISITOR).helpful(false)
                .reason(HelpCenterFeedbackReason.UNCLEAR).build();
        when(feedbackRepository.findByContentIdAndVisitorId("c1", VISITOR)).thenReturn(Optional.of(existing));

        service().submitFeedback(TENANT, "c1",
                HelpCenterFeedbackRequest.builder().visitorId(VISITOR).helpful(false).comment("   ").build());

        verify(feedbackRepository, never()).saveAndFlush(any());
        assertEquals(HelpCenterFeedbackReason.UNCLEAR, existing.getReason());
    }

    @Test
    void submitFeedback_unknownReason_400BeforeTouchingDb() {
        ResponseStatusException ex = assertThrows(ResponseStatusException.class, () -> service().submitFeedback(
                TENANT, "c1", HelpCenterFeedbackRequest.builder()
                        .visitorId(VISITOR).helpful(false).reason("SPAM").build()));
        assertEquals(HttpStatus.BAD_REQUEST, ex.getStatusCode());
        verifyNoInteractions(contentRepository, feedbackRepository);
    }

    @Test
    void normalizeComment_trimsAndCapsLength() {
        assertNull(HelpCenterEngagementService.normalizeComment(null));
        assertNull(HelpCenterEngagementService.normalizeComment("  \n "));
        assertEquals(HelpCenterEngagementService.MAX_COMMENT_LENGTH,
                HelpCenterEngagementService.normalizeComment("x".repeat(800)).length());
    }

    @Test
    void articleFeedback_sumsReasonsAndMapsComments() {
        LocalDateTime since = LocalDateTime.of(2026, 11, 11, 10, 0);
        when(feedbackRepository.countNotHelpfulByReason(TENANT, "c1", since)).thenReturn(List.of(
                reasonCount(HelpCenterFeedbackReason.UNCLEAR, 1L),
                reasonCount(HelpCenterFeedbackReason.OUTDATED, 3L),
                reasonCount(null, 2L)));
        when(feedbackRepository.findNotHelpfulComments(any(), any(), any(), any())).thenReturn(List.of(
                HelpCenterArticleFeedback.builder().reason(HelpCenterFeedbackReason.OUTDATED)
                        .comment("Old prices").updatedAt(LocalDateTime.of(2026, 11, 17, 9, 0)).build()));

        HelpCenterArticleFeedbackResponse result = service().articleFeedback(TENANT, "c1", 7);

        assertEquals(6, result.getNotHelpfulCount());
        assertEquals(HelpCenterFeedbackReason.OUTDATED, result.getReasons().get(0).getReason());
        assertEquals(3, result.getReasons().get(0).getCount());
        assertEquals(1, result.getComments().size());
        assertEquals("Old prices", result.getComments().get(0).getComment());
        assertEquals(LocalDateTime.of(2026, 11, 17, 9, 0), result.getComments().get(0).getSubmittedAt());
    }

    @Test
    void articleFeedback_rejectsOutOfRangeDays() {
        assertThrows(ResponseStatusException.class, () -> service().articleFeedback(TENANT, "c1", 0));
    }

    @Test
    void analytics_mergesLiveArticlesAndRemovedOnesWithStats() {
        when(viewsRepository.sumViewsByContent(TENANT, LocalDate.of(2026, 11, 12)))
                .thenReturn(List.of(views("c1", 40L), views("gone", 5L)));
        when(feedbackRepository.countByContent(TENANT, LocalDateTime.of(2026, 11, 11, 10, 0)))
                .thenReturn(List.of(votes("c1", 3L, 1L)));
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                TENANT, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED))
                .thenReturn(List.of(content("c1", "Popular"), content("c2", "Never viewed")));
        when(contentRepository.findByTenantIdAndIdIn(any(), anyList()))
                .thenReturn(List.of(content("gone", "Unpublished article")));

        HelpCenterAnalyticsResponse result = service().analytics(TENANT, 7);

        assertEquals(45, result.getTotalViews());
        assertEquals(3, result.getTotalHelpful());
        assertEquals(1, result.getTotalNotHelpful());
        assertEquals(0.75, result.getHelpfulRatio());
        List<HelpCenterArticleStatsResponse> rows = result.getArticles();
        assertEquals(List.of("c1", "gone", "c2"), rows.stream().map(HelpCenterArticleStatsResponse::getContentId).toList());
        assertTrue(rows.get(0).isLive());
        assertEquals(0.75, rows.get(0).getHelpfulRatio());
        assertFalse(rows.get(1).isLive());
        assertEquals("Unpublished article", rows.get(1).getTitle());
        assertNull(rows.get(2).getHelpfulRatio());
        assertEquals(0, rows.get(2).getViews());
    }

    @Test
    void analytics_dropsStatsOfDeletedArticles() {
        when(viewsRepository.sumViewsByContent(TENANT, LocalDate.of(2026, 11, 12)))
                .thenReturn(List.of(views("c1", 10L), views("deleted", 7L)));
        when(feedbackRepository.countByContent(TENANT, LocalDateTime.of(2026, 11, 11, 10, 0)))
                .thenReturn(List.of(votes("deleted", 2L, 2L)));
        when(contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                TENANT, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED))
                .thenReturn(List.of(content("c1", "Popular")));
        when(contentRepository.findByTenantIdAndIdIn(any(), anyList())).thenReturn(List.of());

        HelpCenterAnalyticsResponse result = service().analytics(TENANT, 7);

        assertEquals(List.of("c1"), result.getArticles().stream()
                .map(HelpCenterArticleStatsResponse::getContentId).toList());
        assertEquals(10, result.getTotalViews());
        assertEquals(0, result.getTotalHelpful());
        assertEquals(0, result.getTotalNotHelpful());
    }

    @Test
    void analytics_rejectsOutOfRangeDays() {
        assertThrows(ResponseStatusException.class, () -> service().analytics(TENANT, 0));
        assertThrows(ResponseStatusException.class, () -> service().analytics(TENANT, 366));
    }

    private static KnowledgeContent content(String id, String title) {
        return KnowledgeContent.builder().id(id).tenantId(TENANT).title(title).build();
    }

    private static HelpCenterArticleDailyViewsRepository.ContentViewsProjection views(String id, Long count) {
        return new HelpCenterArticleDailyViewsRepository.ContentViewsProjection() {
            public String getContentId() {
                return id;
            }

            public Long getViews() {
                return count;
            }
        };
    }

    private static HelpCenterArticleFeedbackRepository.ReasonCountProjection reasonCount(
            HelpCenterFeedbackReason reason, Long total) {
        return new HelpCenterArticleFeedbackRepository.ReasonCountProjection() {
            public HelpCenterFeedbackReason getReason() {
                return reason;
            }

            public Long getTotal() {
                return total;
            }
        };
    }

    private static HelpCenterArticleFeedbackRepository.ContentFeedbackProjection votes(String id, Long up, Long down) {
        return new HelpCenterArticleFeedbackRepository.ContentFeedbackProjection() {
            public String getContentId() {
                return id;
            }

            public Long getHelpful() {
                return up;
            }

            public Long getNotHelpful() {
                return down;
            }
        };
    }
}
