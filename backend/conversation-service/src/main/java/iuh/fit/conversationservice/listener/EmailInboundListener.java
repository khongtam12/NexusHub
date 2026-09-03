package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import lombok.RequiredArgsConstructor; import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Component @RequiredArgsConstructor @Slf4j
public class EmailInboundListener {

    private final ConversationRepository conversationRepository;
    private final TeamInboxRepository    teamInboxRepository;
    private final ChannelClient          channelClient;
    private final ContactServiceClient   contactServiceClient;

    @RabbitListener(queues = "email.inbound")
    @Transactional
    public void handle(EmailInboundEvent event) {
        log.info("[EmailInbound] Processing email to: {}, subject: '{}'", event.getTo(), event.getSubject());


        EmailChannelVerificationResponse channelInfo = channelClient.verifyEmailChannel(event.getTo()).getBody();
        if (!channelInfo.getValid() || !channelInfo.getIsActive()) {
            log.warn("[EmailInbound] DROP EMAIL: Kênh {} không hợp lệ hoặc đang bị TẮT!", event.getTo());
            return;
        }

        String tenantId = channelInfo.getTenantId();
        String targetInboxId = channelInfo.getTargetInboxId();

        try {

            String contactId = contactServiceClient.getOrCreateEmailContact(
                    tenantId,
                    event.getFromAddress(),
                    event.getFrom()
            );

            Conversation conv = findOrCreate(event, tenantId, contactId, targetInboxId);

            conv.setLastMessageContent(event.getTextBody() != null
                    ? event.getTextBody().substring(0, Math.min(255, event.getTextBody().length()))
                    : "(no content)");
            conv.setLastMessageSentAt(LocalDateTime.now());
            conv.setLastMessageSenderType("CUSTOMER");
            conv.setUnreadCount(conv.getUnreadCount() + 1);
            conversationRepository.save(conv);

            log.info("[EmailInbound] Successfully handled email. conversationId={}, contactId={}", conv.getId(), contactId);
        } catch (Exception e) {
            log.error("[EmailInbound] Failed to process email: {}", e.getMessage(), e);
        }
    }

    private Conversation findOrCreate(EmailInboundEvent event, String tenantId, String contactId, String targetInboxId) {
        if (event.getInReplyTo() != null && !event.getInReplyTo().isBlank()) {
            Optional<Conversation> existing = conversationRepository.findByEmailThreadId(event.getInReplyTo());
            if (existing.isPresent()) return existing.get();
        }

        TeamInbox inbox = null;
        if (targetInboxId != null && !targetInboxId.isBlank()) {
            inbox = teamInboxRepository.findById(targetInboxId).orElse(null);
        }

        Conversation conv = Conversation.builder()
                .tenantId(tenantId)
                .contactId(contactId)
                .channelType("EMAIL")
                .inbox(inbox)
                .status(ConversationStatus.PENDING_AGENT)
                .emailSubject(event.getSubject())
                .emailThreadId(event.getMessageId())
                .emailFrom(event.getFromAddress())
                .lastMessageContent(event.getTextBody() != null
                        ? event.getTextBody().substring(0, Math.min(255, event.getTextBody().length()))
                        : "(no content)")
                .lastMessageSentAt(LocalDateTime.now())
                .createdAt(LocalDateTime.now())
                .updatedAt(LocalDateTime.now())
                .unreadCount(0)
                .build();
        return conversationRepository.save(conv);
    }
}
