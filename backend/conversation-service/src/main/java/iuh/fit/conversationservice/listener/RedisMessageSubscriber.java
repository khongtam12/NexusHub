package iuh.fit.conversationservice.listener;

import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import iuh.fit.conversationservice.dto.event.MessageCreatedEvent;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationMention;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.StateTrigger;
import iuh.fit.conversationservice.outbound.repository.OutboundCampaignRecipientRepository;
import iuh.fit.conversationservice.repository.ConversationMentionRepository;
import iuh.fit.conversationservice.repository.ConversationRepository;
import iuh.fit.conversationservice.service.ConversationMetricsService;
import iuh.fit.conversationservice.service.ConversationTransitionRecorder;
import iuh.fit.conversationservice.service.SlaClockService;
import iuh.fit.conversationservice.service.TicketAutomationService;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Slf4j
@Component
public class RedisMessageSubscriber implements MessageListener {
    private final ConversationRepository conversationRepository;
    private final ObjectMapper objectMapper = new ObjectMapper()
            .registerModule(new JavaTimeModule());
    private final ConversationMentionRepository conversationMentionRepository;
    private final ConversationTransitionRecorder transitionRecorder;
    private final ConversationMetricsService metricsService;
    private final SlaClockService slaClockService;
    private final TicketAutomationService ticketAutomationService;
    private final OutboundCampaignRecipientRepository campaignRecipientRepository;

    // @Value("${app.timezone:Asia/Ho_Chi_Minh}")
    // private String appTimezone;

    public RedisMessageSubscriber(ConversationRepository conversationRepository,
            ConversationMentionRepository conversationMentionRepository,
            ConversationTransitionRecorder transitionRecorder,
            ConversationMetricsService metricsService,
            SlaClockService slaClockService,
            TicketAutomationService ticketAutomationService,
            OutboundCampaignRecipientRepository campaignRecipientRepository) {
        this.conversationRepository = conversationRepository;
        this.conversationMentionRepository = conversationMentionRepository;
        this.transitionRecorder = transitionRecorder;
        this.metricsService = metricsService;
        this.slaClockService = slaClockService;
        this.ticketAutomationService = ticketAutomationService;
        this.campaignRecipientRepository = campaignRecipientRepository;
    }

    @Override
    public void onMessage(Message message, byte @Nullable [] pattern) {
        try {
            String body = new String(message.getBody());
            MessageCreatedEvent event = objectMapper.readValue(body, MessageCreatedEvent.class);
            log.info("Received Redis event for conversationId={}", event.getConversationId());
            Conversation conv = conversationRepository.findByIdWithInbox(event.getConversationId()).orElse(null);
            if (conv != null) {
                LocalDateTime localTime = event.getSentAt() != null
                        ? LocalDateTime.ofInstant(event.getSentAt(), ZoneOffset.UTC)
                        : LocalDateTime.now(ZoneOffset.UTC);

                // Chỉ cập nhật lastMessage nếu không phải ghi chú nội bộ
                if (!Boolean.TRUE.equals(event.getIsInternal())) {
                    conv.setLastMessageContent(resolveLastMessageContent(event));
                    conv.setLastMessageSentAt(localTime);
                    conv.setLastMessageSenderType(event.getSenderType());
                    conv.setUpdatedAt(LocalDateTime.now(ZoneOffset.UTC));
                    updateUnreadCount(conv, event);

                    ConversationStatus previousStatus = conv.getStatus();
                    String previousAssignedAgentId = conv.getAssignedAgentId();
                    boolean selfAssigned = false;

                    if ("AGENT".equals(event.getSenderType())
                            && event.getSenderId() != null && !event.getSenderId().isBlank()
                            && !event.getSenderId().startsWith("system:")
                            && (conv.getAssignedAgentId() == null || conv.getAssignedAgentId().isBlank())) {
                        boolean shouldSelfAssign = true;
                        if (conv.getInbox() != null && conv.getInbox().getSelfAssignOnReply() != null) {
                            System.out.println("selfAssignOnReply=" + conv.getInbox().getSelfAssignOnReply());
                            shouldSelfAssign = conv.getInbox().getSelfAssignOnReply();
                        }

                        if (shouldSelfAssign) {
                            conv.setAssignedAgentId(event.getSenderId());
                            conv.setStatus(ConversationStatus.AGENT_HANDLED);
                            selfAssigned = true;
                            log.info("Self-assigned conversation {} to agent {} on reply",
                                    conv.getId(), event.getSenderId());
                        } else {
                            log.info("Self-assign on reply disabled for conversation {}", conv.getId());
                        }
                    }

                    Conversation saved = conversationRepository.save(conv);
                    if (selfAssigned) {
                        try {
                            transitionRecorder.record(saved, previousStatus, previousAssignedAgentId,
                                    StateTrigger.AGENT_TAKE_OVER, "self_assign_on_reply");
                        } catch (Exception e) {
                            log.error("Failed to record self-assign transition for conversationId={}",
                                    event.getConversationId(), e);
                        }
                    }
                    try {
                        metricsService.onMessage(saved.getId(), event.getSenderType(), event.getSenderId(),
                                localTime);
                    } catch (Exception e) {
                        log.error("Failed to update message metrics for conversationId={}",
                                event.getConversationId(), e);
                    }
                    try {
                        slaClockService.onMessage(saved, event.getSenderType(), event.getSenderId(),
                                event.getSentAt());
                    } catch (Exception e) {
                        log.error("Failed to update SLA for conversationId={}", event.getConversationId(), e);
                    }
                    try {
                        ticketAutomationService.onMessage(saved, event.getSenderType(), event.getSenderId());
                    } catch (Exception e) {
                        log.error("Failed to update ticket for conversationId={}", event.getConversationId(), e);
                    }
                    if ("CUSTOMER".equalsIgnoreCase(event.getSenderType())) {
                        try {
                            campaignRecipientRepository.markReplied(saved.getId(), Instant.now());
                        } catch (Exception e) {
                            log.error("Failed to mark campaign reply for conversationId={}", event.getConversationId(), e);
                        }
                    }
                    log.info("Successfully updated lastMessage for conversationId={}", event.getConversationId());
                }

                // Tạo bản ghi mention nếu là ghi chú nội bộ có @mention
                if (Boolean.TRUE.equals(event.getIsInternal())
                        && event.getMentionedAgentIds() != null
                        && !event.getMentionedAgentIds().isEmpty()) {

                    log.info("Processing {} mentions for conversationId={}",
                            event.getMentionedAgentIds().size(), event.getConversationId());

                    for (String agentId : event.getMentionedAgentIds()) {
                        if (agentId == null || agentId.isBlank())
                            continue;

                        boolean exists = conversationMentionRepository
                                .existsByMessageIdAndMentionedAgentId(event.getMessageId(), agentId);
                        if (exists) {
                            log.info("Mention already exists for messageId={} agentId={}", event.getMessageId(),
                                    agentId);
                            continue;
                        }

                        ConversationMention mention = ConversationMention.builder()
                                .tenantId(conv.getTenantId())
                                .conversation(conv)
                                .messageId(event.getMessageId())
                                .mentionedAgentId(agentId)
                                .mentionedByAgentId(event.getSenderId())
                                .preview(event.getContent())
                                .internal(true)
                                .isRead(false)
                                .build();

                        conversationMentionRepository.save(mention);
                        log.info("Saved ConversationMention for agentId={} in conversationId={}", agentId,
                                event.getConversationId());
                    }
                }
            } else {
                log.warn("Conversation not found for conversationId={}", event.getConversationId());
            }
        } catch (Exception e) {
            log.error("Failed to process Redis message event", e);
        }

    }

    private void updateUnreadCount(Conversation conv, MessageCreatedEvent event) {
        if ("CUSTOMER".equalsIgnoreCase(event.getSenderType())) {
            if ("EMAIL".equalsIgnoreCase(event.getMessageType())
                    && "INBOUND".equalsIgnoreCase(event.getDirection())) {
                return;
            }

            int currentUnread = conv.getUnreadCount() != null ? conv.getUnreadCount() : 0;
            conv.setUnreadCount(currentUnread + 1);
            return;
        }

        conv.setUnreadCount(0);
    }

    private String resolveLastMessageContent(MessageCreatedEvent event) {
        if (event.getSubject() != null && !event.getSubject().isBlank()) {
            return event.getSubject().length() > 255
                    ? event.getSubject().substring(0, 255)
                    : event.getSubject();
        }

        if (event.getContent() != null && !event.getContent().isBlank()) {
            return event.getContent().length() > 255
                    ? event.getContent().substring(0, 255)
                    : event.getContent();
        }

        return "(no content)";
    }
}
