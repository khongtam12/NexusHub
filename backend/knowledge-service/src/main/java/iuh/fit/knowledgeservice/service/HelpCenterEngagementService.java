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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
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
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class HelpCenterEngagementService {
    private static final Pattern VISITOR_ID = Pattern.compile("^[A-Za-z0-9-]{8,64}$");
    private static final LocalDate ALL_TIME = LocalDate.of(1970, 1, 1);
    static final int MAX_COMMENT_LENGTH = 500;
    static final int MAX_COMMENTS = 50;

    private final KnowledgeContentRepository contentRepository;
    private final HelpCenterArticleDailyViewsRepository viewsRepository;
    private final HelpCenterArticleFeedbackRepository feedbackRepository;
    private final HelpCenterViewCounter viewCounter;
    private final Clock clock;

    @Autowired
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

    public void submitFeedback(String tenantId, String contentId, HelpCenterFeedbackRequest request) {
        if (request == null || request.getHelpful() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "helpful is required");
        }
        String visitorId = request.getVisitorId() == null ? "" : request.getVisitorId().trim();
        if (!VISITOR_ID.matcher(visitorId).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "visitorId is invalid");
        }
        HelpCenterFeedbackReason reason = parseReason(request.getReason());
        String comment = normalizeComment(request.getComment());
        requireLiveArticle(tenantId, contentId);

        boolean helpful = request.getHelpful();
        try {
            upsertFeedback(tenantId, contentId, visitorId, helpful, reason, comment);
        } catch (DataIntegrityViolationException race) {
            upsertFeedback(tenantId, contentId, visitorId, helpful, reason, comment);
        }
    }

    private static HelpCenterFeedbackReason parseReason(String reason) {
        if (reason == null || reason.isBlank()) {
            return null;
        }
        try {
            return HelpCenterFeedbackReason.valueOf(reason.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "reason is invalid");
        }
    }

    static String normalizeComment(String comment) {
        if (comment == null) {
            return null;
        }
        String trimmed = comment.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > MAX_COMMENT_LENGTH ? trimmed.substring(0, MAX_COMMENT_LENGTH).trim() : trimmed;
    }

    private void upsertFeedback(String tenantId, String contentId, String visitorId, boolean helpful,
            HelpCenterFeedbackReason reason, String comment) {
        LocalDateTime now = LocalDateTime.now(clock);
        boolean hasDetails = reason != null || comment != null;
        HelpCenterArticleFeedback feedback = feedbackRepository.findByContentIdAndVisitorId(contentId, visitorId)
                .orElseGet(() -> HelpCenterArticleFeedback.builder()
                        .tenantId(tenantId)
                        .contentId(contentId)
                        .visitorId(visitorId)
                        .createdAt(now)
                        .build());
        if (feedback.getId() != null && Boolean.valueOf(helpful).equals(feedback.getHelpful())
                && (helpful || !hasDetails)) {
            return;
        }
        feedback.setHelpful(helpful);
        if (helpful) {
            feedback.setReason(null);
            feedback.setComment(null);
        } else if (hasDetails) {
            feedback.setReason(reason);
            feedback.setComment(comment);
        }
        feedback.setUpdatedAt(now);
        feedbackRepository.saveAndFlush(feedback);
    }

    @Transactional(readOnly = true)
    public HelpCenterArticleFeedbackResponse articleFeedback(String tenantId, String contentId, Integer days) {
        requireValidDays(days);
        LocalDateTime since = sinceTime(days);
        List<HelpCenterArticleFeedbackResponse.ReasonCount> reasons = new ArrayList<>();
        long total = 0;
        for (HelpCenterArticleFeedbackRepository.ReasonCountProjection row
                : feedbackRepository.countNotHelpfulByReason(tenantId, contentId, since)) {
            long count = nullToZero(row.getTotal());
            total += count;
            reasons.add(HelpCenterArticleFeedbackResponse.ReasonCount.builder()
                    .reason(row.getReason())
                    .count(count)
                    .build());
        }
        reasons.sort(Comparator.comparingLong(HelpCenterArticleFeedbackResponse.ReasonCount::getCount).reversed());
        List<HelpCenterArticleFeedbackResponse.Comment> comments = feedbackRepository
                .findNotHelpfulComments(tenantId, contentId, since, PageRequest.of(0, MAX_COMMENTS)).stream()
                .map(f -> HelpCenterArticleFeedbackResponse.Comment.builder()
                        .reason(f.getReason())
                        .comment(f.getComment())
                        .submittedAt(f.getUpdatedAt())
                        .build())
                .toList();
        return HelpCenterArticleFeedbackResponse.builder()
                .contentId(contentId)
                .notHelpfulCount(total)
                .reasons(reasons)
                .comments(comments)
                .build();
    }

    private static void requireValidDays(Integer days) {
        if (days != null && (days < 1 || days > 365)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "days must be between 1 and 365");
        }
    }

    private LocalDateTime sinceTime(Integer days) {
        return days == null ? ALL_TIME.atStartOfDay() : LocalDateTime.now(clock).minusDays(days);
    }

    @Transactional(readOnly = true)
    public HelpCenterAnalyticsResponse analytics(String tenantId, Integer days) {
        requireValidDays(days);
        LocalDate sinceDate = days == null ? ALL_TIME : LocalDate.now(clock).minusDays(days - 1L);
        LocalDateTime sinceTime = sinceTime(days);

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
        otherTitles.forEach((id, title) -> rows.add(row(id, title, false, views, votes)));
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
