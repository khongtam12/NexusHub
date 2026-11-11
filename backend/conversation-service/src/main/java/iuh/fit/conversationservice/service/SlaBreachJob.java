package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.ConversationSlaTarget;
import iuh.fit.conversationservice.model.SlaTargetStatus;
import iuh.fit.conversationservice.repository.ConversationSlaRepository;
import iuh.fit.conversationservice.repository.ConversationSlaTargetRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Mỗi phút đánh dấu các mục tiêu SLA đang chạy đã quá hạn là BREACHED và phát realtime.
 * Trạng thái "sắp trễ" không cần job: frontend tự so với warnAt.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SlaBreachJob {

    private final ConversationSlaTargetRepository targetRepository;
    private final ConversationSlaRepository slaRepository;
    private final SlaRealtimePublisher realtimePublisher;
    private final SlaMapper mapper;
    private final Clock clock;

    @Scheduled(fixedDelayString = "${app.sla.breach-poll-ms:60000}")
    @Transactional
    public void markBreached() {
        Instant now = clock.instant();
        List<ConversationSlaTarget> overdue =
                targetRepository.findTop500ByStatusAndDueAtLessThanEqualOrderByDueAtAsc(SlaTargetStatus.ACTIVE, now);
        if (overdue.isEmpty()) {
            return;
        }

        Map<String, String> conversations = new LinkedHashMap<>();
        for (ConversationSlaTarget target : overdue) {
            target.setStatus(SlaTargetStatus.BREACHED);
            targetRepository.save(target);
            conversations.put(target.getConversationId(), target.getTenantId());
        }
        conversations.forEach((conversationId, tenantId) -> slaRepository.findById(conversationId)
                .ifPresent(sla -> realtimePublisher.publish(tenantId, conversationId,
                        mapper.toResponse(sla, targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId)))));
        log.info("Marked {} SLA targets as breached across {} conversations", overdue.size(), conversations.size());
    }
}
