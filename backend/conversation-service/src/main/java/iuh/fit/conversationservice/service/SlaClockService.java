package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.dto.response.ConversationSlaResponse;
import iuh.fit.conversationservice.exception.AppException;
import iuh.fit.conversationservice.exception.ErrorCode;
import iuh.fit.conversationservice.mapper.SlaMapper;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Luật chạy/dừng đồng hồ SLA (docs/slas-plan.md, mục 3.2):
 * <ul>
 *   <li>Lần đầu hội thoại cần người xử lý: gắn policy theo team inbox (hoặc mặc định), bắt đầu FRT và TTR.</li>
 *   <li>Agent gửi tin (không tính bot, hệ thống, ghi chú nội bộ): FRT/NRT đang mở hoàn thành.</li>
 *   <li>Khách nhắn khi agent đã từng trả lời và không còn FRT/NRT mở: bắt đầu NRT.</li>
 *   <li>Resolved: TTR đạt, FRT/NRT chưa xong bị huỷ.</li>
 *   <li>Mở lại (vào trạng thái cần người xử lý khi không còn TTR mở): bắt đầu TTR mới.</li>
 *   <li>Chuyển team inbox: giữ nguyên.</li>
 * </ul>
 * Mọi mốc thời gian là Instant (UTC) lấy từ {@link Clock}, trừ thời điểm gửi tin lấy từ sự kiện.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SlaClockService {

    /** Mục tiêu "sắp trễ" khi đã dùng 80% thời gian (còn dưới 20%). */
    static final int WARN_PERCENT = 80;
    private static final String AUTOMATED_SENDER_PREFIX = "system:";

    private final ConversationSlaRepository slaRepository;
    private final ConversationSlaTargetRepository targetRepository;
    private final SlaPolicyRepository policyRepository;
    private final ConversationMetricsRepository metricsRepository;
    private final ConversationRepository conversationRepository;
    private final BusinessHoursCalculator businessHoursCalculator;
    private final SlaRealtimePublisher realtimePublisher;
    private final SlaMapper mapper;
    private final Clock clock;

    // ------------------------------------------------------------------ hooks

    /** Gọi sau mỗi lần hội thoại đổi trạng thái/assignee (từ ConversationTransitionRecorder). */
    @Transactional
    public void onTransition(Conversation conversation, ConversationStatus fromStatus) {
        ConversationStatus toStatus = conversation.getStatus();
        if (toStatus == null || toStatus == fromStatus) {
            return;
        }
        Instant now = clock.instant();
        Optional<ConversationSla> existing = slaRepository.findById(conversation.getId());

        if (existing.isEmpty()) {
            if (needsHuman(toStatus)) {
                attach(conversation, now);
            }
            return;
        }
        ConversationSla sla = existing.get();
        if (sla.isRemoved()) {
            return;
        }

        List<ConversationSlaTarget> targets = targetRepository.findByConversationIdOrderByStartedAtAsc(conversation.getId());
        boolean changed = false;
        if (toStatus == ConversationStatus.RESOLVED) {
            changed = closeOnResolve(targets, now);
        } else if (needsHuman(toStatus) && sla.getResolutionMinutes() != null
                && targets.stream().noneMatch(t -> t.getMetric() == SlaMetric.RESOLUTION && isOpen(t))
                && targets.stream().anyMatch(t -> t.getMetric() == SlaMetric.RESOLUTION)) {
            // Đã từng có TTR và giờ không còn TTR mở: hội thoại được mở lại.
            startTarget(conversation, sla, SlaMetric.RESOLUTION, sla.getResolutionMinutes(), now);
            changed = true;
        }
        if (changed) {
            publish(conversation.getTenantId(), conversation.getId());
        }
    }

    /** Gọi khi có tin nhắn không phải ghi chú nội bộ (từ RedisMessageSubscriber). */
    @Transactional
    public void onMessage(Conversation conversation, String senderType, String senderId, Instant sentAt) {
        if (senderType == null) {
            return;
        }
        Optional<ConversationSla> existing = slaRepository.findById(conversation.getId());
        if (existing.isEmpty() || existing.get().isRemoved()) {
            return;
        }
        ConversationSla sla = existing.get();
        Instant at = sentAt != null ? sentAt : clock.instant();
        List<ConversationSlaTarget> targets = targetRepository.findByConversationIdOrderByStartedAtAsc(conversation.getId());

        String sender = senderType.toUpperCase();
        boolean changed = false;
        if ("AGENT".equals(sender) && !isAutomated(senderId)) {
            changed = completeResponses(targets, at);
        } else if ("CUSTOMER".equals(sender) && shouldStartNextResponse(conversation, sla, targets)) {
            startTarget(conversation, sla, SlaMetric.NEXT_RESPONSE, sla.getNextResponseMinutes(), at);
            changed = true;
        }
        if (changed) {
            publish(conversation.getTenantId(), conversation.getId());
        }
    }

    // ------------------------------------------------------------------ API

    /** SLA của hội thoại, hoặc null nếu hội thoại chưa từng được gắn SLA. */
    @Transactional(readOnly = true)
    public ConversationSlaResponse get(String tenantId, String conversationId) {
        requireConversation(tenantId, conversationId);
        return slaRepository.findById(conversationId)
                .map(sla -> mapper.toResponse(sla, targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId)))
                .orElse(null);
    }

    /** Gỡ SLA (quyền inbox:remove_sla do gateway kiểm tra): huỷ mục tiêu đang chạy, không tạo mục tiêu mới. */
    @Transactional
    public ConversationSlaResponse remove(String tenantId, String conversationId, String userId) {
        requireConversation(tenantId, conversationId);
        ConversationSla sla = slaRepository.findById(conversationId)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_SLA_NOT_FOUND));
        if (!sla.isRemoved()) {
            Instant now = clock.instant();
            sla.setRemoved(true);
            sla.setRemovedAt(now);
            sla.setRemovedBy(userId);
            slaRepository.save(sla);
            for (ConversationSlaTarget target : targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId)) {
                if (isOpen(target)) {
                    if (target.getStatus() == SlaTargetStatus.ACTIVE) {
                        target.setStatus(SlaTargetStatus.CANCELLED);
                    }
                    target.setCompletedAt(now);
                    targetRepository.save(target);
                }
            }
            publish(tenantId, conversationId);
        }
        return mapper.toResponse(sla, targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId));
    }

    // ------------------------------------------------------------------ internals

    private void attach(Conversation conversation, Instant now) {
        Optional<SlaPolicy> policy = selectPolicy(conversation);
        if (policy.isEmpty()) {
            return;
        }
        SlaPolicy p = policy.get();
        ConversationSla sla = slaRepository.save(ConversationSla.builder()
                .conversationId(conversation.getId())
                .tenantId(conversation.getTenantId())
                .policyId(p.getId())
                .policyName(p.getName())
                .firstResponseMinutes(p.getFirstResponseMinutes())
                .nextResponseMinutes(p.getNextResponseMinutes())
                .resolutionMinutes(p.getResolutionMinutes())
                .businessHoursOnly(p.isBusinessHoursOnly())
                .attachedAt(now)
                .build());
        if (sla.getFirstResponseMinutes() != null) {
            startTarget(conversation, sla, SlaMetric.FIRST_RESPONSE, sla.getFirstResponseMinutes(), now);
        }
        if (sla.getResolutionMinutes() != null) {
            startTarget(conversation, sla, SlaMetric.RESOLUTION, sla.getResolutionMinutes(), now);
        }
        log.info("Attached SLA policy {} to conversation {}", p.getId(), conversation.getId());
        publish(conversation.getTenantId(), conversation.getId());
    }

    /** Policy riêng của team inbox, nếu không có thì policy mặc định đang bật của workspace. */
    private Optional<SlaPolicy> selectPolicy(Conversation conversation) {
        TeamInbox inbox = conversation.getInbox();
        if (inbox != null) {
            List<SlaPolicy> forInbox = policyRepository.findActiveForInbox(conversation.getTenantId(), inbox.getId());
            if (!forInbox.isEmpty()) {
                return Optional.of(forInbox.get(0));
            }
        }
        return policyRepository.findFirstByTenantIdAndDefaultPolicyTrueAndActiveTrue(conversation.getTenantId());
    }

    private void startTarget(Conversation conversation, ConversationSla sla, SlaMetric metric, int minutes, Instant start) {
        TeamInbox inbox = sla.isBusinessHoursOnly() ? conversation.getInbox() : null;
        targetRepository.save(ConversationSlaTarget.builder()
                .tenantId(conversation.getTenantId())
                .conversationId(conversation.getId())
                .metric(metric)
                .targetMinutes(minutes)
                .businessHoursOnly(sla.isBusinessHoursOnly())
                .startedAt(start)
                .warnAt(businessHoursCalculator.addMinutes(inbox, start, (long) minutes * WARN_PERCENT / 100))
                .dueAt(businessHoursCalculator.addMinutes(inbox, start, minutes))
                .status(SlaTargetStatus.ACTIVE)
                .build());
    }

    private boolean closeOnResolve(List<ConversationSlaTarget> targets, Instant now) {
        boolean changed = false;
        for (ConversationSlaTarget target : targets) {
            if (!isOpen(target)) {
                continue;
            }
            if (target.getStatus() == SlaTargetStatus.ACTIVE) {
                target.setStatus(target.getMetric() == SlaMetric.RESOLUTION ? SlaTargetStatus.MET : SlaTargetStatus.CANCELLED);
            }
            target.setCompletedAt(now);
            targetRepository.save(target);
            changed = true;
        }
        return changed;
    }

    private boolean completeResponses(List<ConversationSlaTarget> targets, Instant at) {
        boolean changed = false;
        for (ConversationSlaTarget target : targets) {
            if (target.getMetric() == SlaMetric.RESOLUTION || !isOpen(target)) {
                continue;
            }
            Instant completedAt = at.isBefore(target.getStartedAt()) ? target.getStartedAt() : at;
            if (target.getStatus() == SlaTargetStatus.ACTIVE) {
                target.setStatus(completedAt.isAfter(target.getDueAt()) ? SlaTargetStatus.BREACHED : SlaTargetStatus.MET);
            }
            target.setCompletedAt(completedAt);
            targetRepository.save(target);
            changed = true;
        }
        return changed;
    }

    private boolean shouldStartNextResponse(Conversation conversation, ConversationSla sla, List<ConversationSlaTarget> targets) {
        if (sla.getNextResponseMinutes() == null || conversation.getStatus() == ConversationStatus.RESOLVED) {
            return false;
        }
        boolean responseOpen = targets.stream().anyMatch(t -> t.getMetric() != SlaMetric.RESOLUTION && isOpen(t));
        if (responseOpen) {
            return false;
        }
        boolean agentReplied = targets.stream()
                .anyMatch(t -> t.getMetric() != SlaMetric.RESOLUTION && t.getCompletedAt() != null
                        && t.getStatus() != SlaTargetStatus.CANCELLED)
                || metricsRepository.findById(conversation.getId())
                .map(m -> m.getFirstAgentReplyAt() != null)
                .orElse(false);
        return agentReplied;
    }

    private void publish(String tenantId, String conversationId) {
        slaRepository.findById(conversationId).ifPresent(sla -> realtimePublisher.publish(tenantId, conversationId,
                mapper.toResponse(sla, targetRepository.findByConversationIdOrderByStartedAtAsc(conversationId))));
    }

    private void requireConversation(String tenantId, String conversationId) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new AppException(ErrorCode.CONVERSATION_NOT_EXISTED));
        if (!conversation.getTenantId().equals(tenantId)) {
            throw new AppException(ErrorCode.CONVERSATION_NOT_EXISTED);
        }
    }

    /** Mục tiêu chưa kết thúc: đang chạy, hoặc đã trễ nhưng chưa hoàn thành. */
    static boolean isOpen(ConversationSlaTarget target) {
        return target.getCompletedAt() == null
                && (target.getStatus() == SlaTargetStatus.ACTIVE || target.getStatus() == SlaTargetStatus.BREACHED);
    }

    private static boolean needsHuman(ConversationStatus status) {
        return status == ConversationStatus.PENDING_AGENT || status == ConversationStatus.AGENT_HANDLED;
    }

    private static boolean isAutomated(String senderId) {
        return senderId != null && senderId.startsWith(AUTOMATED_SENDER_PREFIX);
    }
}
