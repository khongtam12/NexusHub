package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.MessageServiceClient;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.model.ConversationStatus;
import iuh.fit.conversationservice.model.TeamInbox;
import iuh.fit.conversationservice.outbound.dto.OutboundMessageRequest;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;

@Service
@Slf4j
public class ChatAwayMessageService {

    static final Duration RESEND_INTERVAL = Duration.ofHours(12);
    static final String SENDER_ID = "system:away-message";
    static final String DEFAULT_MESSAGE = "Cảm ơn bạn đã liên hệ. Hiện đang ngoài giờ làm việc, "
            + "chúng tôi sẽ phản hồi ngay khi quay lại.";

    private static final Set<ConversationStatus> HUMAN_STATUSES =
            Set.of(ConversationStatus.PENDING_AGENT, ConversationStatus.AGENT_HANDLED);

    private final ConversationRepository conversationRepository;
    private final OfficeHoursEvaluator officeHoursEvaluator;
    private final MessageServiceClient messageServiceClient;
    private final Clock clock;
    private final TransactionTemplate transactionTemplate;

    public ChatAwayMessageService(ConversationRepository conversationRepository,
            OfficeHoursEvaluator officeHoursEvaluator,
            MessageServiceClient messageServiceClient,
            Clock clock,
            PlatformTransactionManager transactionManager) {
        this.conversationRepository = conversationRepository;
        this.officeHoursEvaluator = officeHoursEvaluator;
        this.messageServiceClient = messageServiceClient;
        this.clock = clock;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.transactionTemplate.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public void requestFor(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    sendIfEligible(conversationId);
                }
            });
            return;
        }
        sendIfEligible(conversationId);
    }

    private void sendIfEligible(String conversationId) {
        try {
            OutboundMessageRequest request = transactionTemplate.execute(status -> claim(conversationId));
            if (request != null) {
                messageServiceClient.sendMessage(request);
            }
        } catch (Exception e) {
            log.warn("Không gửi được tin nhắn ngoài giờ conversationId={}: {}", conversationId, e.getMessage());
        }
    }

    private OutboundMessageRequest claim(String conversationId) {
        Conversation conversation = conversationRepository.findByIdWithInbox(conversationId).orElse(null);
        Instant now = clock.instant();
        if (!isEligible(conversation, now)) {
            return null;
        }

        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (conversationRepository.claimAwayMessage(conversationId, nowUtc, nowUtc.minus(RESEND_INTERVAL)) == 0) {
            return null;
        }

        return OutboundMessageRequest.builder()
                .conversationId(conversation.getId())
                .tenantId(conversation.getTenantId())
                .direction("OUTBOUND")
                .senderType("BOT")
                .senderId(SENDER_ID)
                .messageType("TEXT")
                .content(messageOf(conversation.getInbox()))
                .payload(Map.of("awayMessage", true))
                .build();
    }

    private boolean isEligible(Conversation conversation, Instant now) {
        if (conversation == null) {
            return false;
        }
        if ("EMAIL".equalsIgnoreCase(conversation.getChannelType())) {
            return false;
        }
        if (!HUMAN_STATUSES.contains(conversation.getStatus())) {
            return false;
        }
        TeamInbox inbox = conversation.getInbox();
        if (inbox == null || !Boolean.TRUE.equals(inbox.getAwayMessageEnabled())) {
            return false;
        }
        return officeHoursEvaluator.isOutsideOfficeHours(inbox, now);
    }

    private String messageOf(TeamInbox inbox) {
        String message = inbox.getOutOfOfficeMessage();
        return message == null || message.isBlank() ? DEFAULT_MESSAGE : message;
    }
}
