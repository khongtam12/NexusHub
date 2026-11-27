package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationDetailResponse;
import iuh.fit.conversationservice.dto.response.ConversationListResponse;
import iuh.fit.conversationservice.dto.response.ConversationPageResponse;
import iuh.fit.conversationservice.dto.response.SlaSummary;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Thông tin SLA cho các màn hình inbox: badge trong danh sách (gắn theo lô, một query cho cả trang),
 * danh sách và bộ đếm của view SLA Warning.
 */
@Service
@RequiredArgsConstructor
public class SlaSummaryService {
    public org.springframework.data.jpa.domain.Specification<iuh.fit.conversationservice.model.Conversation> warningScope() {
        java.time.Instant now = clock.instant();
        return (c, q, cb) -> {
            var sub = q.subquery(Integer.class);
            var target = sub.from(iuh.fit.conversationservice.model.ConversationSlaTarget.class);
            sub.select(cb.literal(1)).where(cb.equal(target.get("tenantId"), c.get("tenantId")),
                    cb.equal(target.get("sla").get("conversationId"), c.get("id")),
                    cb.isNull(target.get("completedAt")),
                    cb.or(cb.equal(target.get("status"), iuh.fit.conversationservice.model.SlaTargetStatus.BREACHED),
                            cb.and(cb.equal(target.get("status"), iuh.fit.conversationservice.model.SlaTargetStatus.ACTIVE),
                                    cb.lessThanOrEqualTo(target.<java.time.Instant>get("warnAt"), now))));
            return cb.and(cb.exists(sub), cb.notEqual(c.get("status"),
                    iuh.fit.conversationservice.model.ConversationStatus.RESOLVED));
        };
    }

    private static final Comparator<ConversationSlaTarget> URGENCY = Comparator
            .comparing((ConversationSlaTarget t) -> t.getStatus() == SlaTargetStatus.BREACHED ? 0 : 1)
            .thenComparing(ConversationSlaTarget::getDueAt);

    private final ConversationSlaTargetRepository targetRepository;
    private final Clock clock;

    /**
     * Gắn SLA vào kết quả của endpoint đọc (trang hội thoại, danh sách, hoặc chi tiết).
     * Kiểu khác thì trả nguyên.
     */
    @Transactional(readOnly = true)
    public Object attach(Object result) {
        if (result instanceof ConversationPageResponse page && page.getConversations() != null) {
            attachToList(page.getConversations());
        } else if (result instanceof List<?> list) {
            List<ConversationListResponse> items = list.stream()
                    .filter(ConversationListResponse.class::isInstance)
                    .map(ConversationListResponse.class::cast)
                    .toList();
            attachToList(items);
        } else if (result instanceof ConversationDetailResponse detail && detail.getId() != null) {
            detail.setSla(summarize(List.of(detail.getId())).get(detail.getId()));
        }
        return result;
    }

    /** Mục tiêu gấp nhất đang mở của từng hội thoại; hội thoại không có thì không có trong map. */
    @Transactional(readOnly = true)
    public Map<String, SlaSummary> summarize(Collection<String> conversationIds) {
        if (conversationIds.isEmpty()) {
            return Map.of();
        }
        return targetRepository.findOpenByConversationIds(conversationIds).stream()
                .collect(Collectors.groupingBy(ConversationSlaTarget::getConversationId))
                .entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, e -> toSummary(e.getValue().stream().min(URGENCY).orElseThrow())));
    }

    /** Một trang id hội thoại cần chú ý (sắp trễ hoặc đã trễ), hạn sớm nhất trước. */
    @Transactional(readOnly = true)
    public Page<String> warningConversationIds(String tenantId, int page, int size) {
        return targetRepository.findWarningConversationIds(tenantId, clock.instant(),
                PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), 100)));
    }

    @Transactional(readOnly = true)
    public int countWarning(String tenantId) {
        if (tenantId == null || tenantId.isBlank()) {
            return 0;
        }
        return (int) targetRepository.findWarningConversationIds(tenantId, clock.instant(), PageRequest.of(0, 1))
                .getTotalElements();
    }

    private void attachToList(List<ConversationListResponse> items) {
        Set<String> ids = items.stream().map(ConversationListResponse::getId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        Map<String, SlaSummary> summaries = summarize(ids);
        items.forEach(item -> item.setSla(summaries.get(item.getId())));
    }

    private static SlaSummary toSummary(ConversationSlaTarget target) {
        return SlaSummary.builder()
                .metric(target.getMetric())
                .status(target.getStatus())
                .startedAt(target.getStartedAt())
                .warnAt(target.getWarnAt())
                .dueAt(target.getDueAt())
                .build();
    }
}
