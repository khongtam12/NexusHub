package iuh.fit.knowledgeservice.service;

import iuh.fit.knowledgeservice.dto.request.HelpCenterFeedbackRequest;
import iuh.fit.knowledgeservice.dto.response.HelpCenterAnalyticsResponse;
import iuh.fit.knowledgeservice.dto.response.HelpCenterArticleStatsResponse;
import iuh.fit.knowledgeservice.model.ContentStatus;
import iuh.fit.knowledgeservice.model.ContentType;
import iuh.fit.knowledgeservice.model.HelpCenterArticleFeedback;
import iuh.fit.knowledgeservice.model.KnowledgeContent;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleDailyViewsRepository;
import iuh.fit.knowledgeservice.repository.HelpCenterArticleFeedbackRepository;
import iuh.fit.knowledgeservice.repository.KnowledgeContentRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * docs/knowledge-completion-plan.md GĐ6 -- lượt xem và 👍/👎 của bài Help Center,
 * cùng số liệu tổng hợp cho trang Knowledge › Analytics.
 */
@Service
public class HelpCenterEngagementService {
    private static final Pattern VISITOR_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final LocalDate ALL_TIME = LocalDate.of(1970, 1, 1);

    private final KnowledgeContentRepository contentRepository;
    private final HelpCenterArticleDailyViewsRepository viewsRepository;
    private final HelpCenterArticleFeedbackRepository feedbackRepository;
    private final HelpCenterViewCounter viewCounter;
    private final Clock clock;

    public HelpCenterEngagementService(KnowledgeContentRepository contentRepository,
            HelpCenterArticleDailyViewsRepository viewsRepository,
            HelpCenterArticleFeedbackRepository feedbackRepository,
            HelpCenterViewCounter viewCounter) {
        this(contentRepository, viewsRepository, feedbackRepository, viewCounter, Clock.systemUTC());
    }

    HelpCenterEngagementService(KnowledgeContentRepository contentRepository,
            HelpCenterArticleDailyViewsRepository viewsRepository,
            HelpCenterArticleFeedbackRepository feedbackRepository,
            HelpCenterViewCounter viewCounter, Clock clock) {
        this.contentRepository = contentRepository;
        this.viewsRepository = viewsRepository;
        this.feedbackRepository = feedbackRepository;
        this.viewCounter = viewCounter;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public void recordView(String tenantId, String contentId) {
        requireLiveArticle(tenantId, contentId);
        viewCounter.increment(tenantId, contentId);
    }

    /** Ghi hoặc đổi phiếu của khách cho bài; bấm lại cùng lựa chọn không cộng thêm. */
    public void submitFeedback(String tenantId, String contentId, HelpCenterFeedbackRequest request) {
        if (request == null || request.getHelpful() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "helpful is required");
        }
        String visitorId = request.getVisitorId() == null ? "" : request.getVisitorId().trim();
        if (!VISITOR_ID.matcher(visitorId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "visitorId is invalid");
        }
        requireLiveArticle(tenantId, contentId);

        boolean helpful = request.getHelpful();
        try {
            upsertFeedback(tenantId, contentId, visitorId, helpful);
        } catch (DataIntegrityViolationException race) {
            // Hai request cùng khách đến song song: bản kia đã chèn trước, cập nhật lên bản đó.
            upsertFeedback(tenantId, contentId, visitorId, helpful);
        }
    }

    private void upsertFeedback(String tenantId, String contentId, String visitorId, boolean helpful) {
        LocalDateTime now = LocalDateTime.now(clock);
        HelpCenterArticleFeedback feedback = feedbackRepository.findByContentIdAndVisitorId(contentId, visitorId)
                .orElseGet(() -> HelpCenterArticleFeedback.builder()
                        .tenantId(tenantId)
                        .contentId(contentId)
                        .visitorId(visitorId)
                        .createdAt(now)
                        .build());
        if (feedback.getId() != null && Boolean.valueOf(helpful).equals(feedback.getHelpful())) {
            return;
        }
        feedback.setHelpful(helpful);
        feedback.setUpdatedAt(now);
        feedbackRepository.saveAndFlush(feedback);
    }

    /**
     * Lượt xem và phiếu theo bài trong {@code days} ngày gần nhất (null = toàn bộ thời gian).
     * Gồm mọi bài đang hiện trên Help Center (kể cả chưa có lượt xem) và các bài đã gỡ nhưng
     * còn số liệu trong khoảng thời gian.
     */
    @Transactional(readOnly = true)
    public HelpCenterAnalyticsResponse analytics(String tenantId, Integer days) {
        if (days != null && (days < 1 || days > 365)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be between 1 and 365");
        }
        LocalDate sinceDate = days == null ? ALL_TIME : LocalDate.now(clock).minusDays(days - 1L);
        LocalDateTime sinceTime = days == null ? ALL_TIME.atStartOfDay() : LocalDateTime.now(clock).minusDays(days);

        Map<String, Long> views = new HashMap<>();
        viewsRepository.sumViewsByContent(tenantId, sinceDate)
                .forEach(row -> views.put(row.getContentId(), nullToZero(row.getViews())));
        Map<String, long[]> votes = new HashMap<>();
        feedbackRepository.countByContent(tenantId, sinceTime)
                .forEach(row -> votes.put(row.getContentId(),
                        new long[]{nullToZero(row.getHelpful()), nullToZero(row.getNotHelpful())}));

        Map<String, KnowledgeContent> live = new LinkedHashMap<>();
        contentRepository.findByTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                        tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED)
                .forEach(c -> live.put(c.getId(), c));

        Set<String> withStatsOnly = new HashSet<>(views.keySet());
        withStatsOnly.addAll(votes.keySet());
        withStatsOnly.removeAll(live.keySet());
        Map<String, String> otherTitles = new HashMap<>();
        if (!withStatsOnly.isEmpty()) {
            contentRepository.findByTenantIdAndIdIn(tenantId, new ArrayList<>(withStatsOnly))
                    .forEach(c -> otherTitles.put(c.getId(), c.getTitle()));
        }

        List<HelpCenterArticleStatsResponse> rows = new ArrayList<>();
        live.values().forEach(c -> rows.add(row(c.getId(), c.getTitle(), true, views, votes)));
        withStatsOnly.forEach(id -> rows.add(row(id, otherTitles.get(id), false, views, votes)));
        rows.sort(Comparator.comparingLong(HelpCenterArticleStatsResponse::getViews).reversed()
                .thenComparing(r -> r.getTitle() == null ? "" : r.getTitle(), String.CASE_INSENSITIVE_ORDER));

        long totalViews = rows.stream().mapToLong(HelpCenterArticleStatsResponse::getViews).sum();
        long totalHelpful = rows.stream().mapToLong(HelpCenterArticleStatsResponse::getHelpfulCount).sum();
        long totalNotHelpful = rows.stream().mapToLong(HelpCenterArticleStatsResponse::getNotHelpfulCount).sum();
        return HelpCenterAnalyticsResponse.builder()
                .totalViews(totalViews)
                .totalHelpful(totalHelpful)
                .totalNotHelpful(totalNotHelpful)
                .helpfulRatio(ratio(totalHelpful, totalNotHelpful))
                .articles(rows)
                .build();
    }

    private static HelpCenterArticleStatsResponse row(String contentId, String title, boolean live,
            Map<String, Long> views, Map<String, long[]> votes) {
        long[] v = votes.getOrDefault(contentId, new long[]{0, 0});
        return HelpCenterArticleStatsResponse.builder()
                .contentId(contentId)
                .title(title)
                .live(live)
                .views(views.getOrDefault(contentId, 0L))
                .helpfulCount(v[0])
                .notHelpfulCount(v[1])
                .helpfulRatio(ratio(v[0], v[1]))
                .build();
    }

    private static Double ratio(long helpful, long notHelpful) {
        long total = helpful + notHelpful;
        return total == 0 ? null : (double) helpful / total;
    }

    private static long nullToZero(Long value) {
        return value == null ? 0L : value;
    }

    private void requireLiveArticle(String tenantId, String contentId) {
        boolean exists = contentRepository.existsByIdAndTenantIdAndTypeAndStatusAndHelpcenterEnabledTrue(
                contentId, tenantId, ContentType.PUBLIC_ARTICLE, ContentStatus.PUBLISHED);
        if (!exists) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Content not found: " + contentId);
        }
    }
}
