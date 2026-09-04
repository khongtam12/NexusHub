package iuh.fit.conversationservice.listener;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.ContactServiceClient;
import iuh.fit.conversationservice.dto.event.EmailInboundEvent;
import iuh.fit.conversationservice.dto.request.SaveEmailMessageRequest;
import iuh.fit.conversationservice.dto.response.EmailChannelVerificationResponse;
import iuh.fit.conversationservice.model.*;
import iuh.fit.conversationservice.repository.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Component
@RequiredArgsConstructor
@Slf4j
public class EmailInboundListener {

    private final ConversationRepository conversationRepository;
    private final TeamInboxRepository teamInboxRepository;
    private final ChannelClient channelClient;
    private final ContactServiceClient contactServiceClient;
    private final RabbitTemplate rabbitTemplate;
    private final String EMAIL_SAVE_TOPIC = "message:email-save-topic";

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

            String senderName = cleanName(event.getFrom());

            String contactId = contactServiceClient.getOrCreateEmailContact(
                    tenantId,
                    event.getFromAddress(),
                    senderName);

            Conversation conv = findOrCreate(event, tenantId, contactId, targetInboxId);

            conv.setLastMessageContent(event.getTextBody() != null
                    ? event.getTextBody().substring(0, Math.min(255, event.getTextBody().length()))
                    : "(no content)");
            conv.setLastMessageSentAt(LocalDateTime.now(ZoneOffset.UTC));
            conv.setLastMessageSenderType("CUSTOMER");
            conv.setUnreadCount(conv.getUnreadCount() + 1);
            conversationRepository.save(conv);
            try {
                SaveEmailMessageRequest rq = SaveEmailMessageRequest.builder()
                        .conversationId(conv.getId())
                        .tenantId(tenantId)
                        .direction("INBOUND")
                        .senderType("CUSTOMER")
                        .senderId(contactId)
                        .senderName(senderName)
                        .messageType("EMAIL")
                        .content(event.getTextBody() != null ? event.getTextBody() : "")
                        .channelMessageId(event.getMessageId())
                        .payload(Map.of(
                                "subject", event.getSubject(),
                                "messageId", event.getMessageId(),
                                "inReplyTo", event.getInReplyTo() != null ? event.getInReplyTo() : "",
                                "from", event.getFrom(),
                                "to", event.getTo(),
                                "htmlBody", event.getHtmlBody() != null ? event.getHtmlBody() : "",
                                "textBody", event.getTextBody() != null ? event.getTextBody() : ""))
                        .build();
                rabbitTemplate.convertAndSend(EMAIL_SAVE_TOPIC, rq);
                log.info("[EmailInbound] Message saved to message-service, conversationId={}", conv.getId());
            } catch (Exception e) {
                log.error("[EmailInbound] Failed to save message to message-service: {}", e.getMessage());
            }

            log.info("[EmailInbound] Successfully handled email. conversationId={}, contactId={}", conv.getId(),
                    contactId);
        } catch (Exception e) {
            log.error("[EmailInbound] Failed to process email: {}", e.getMessage(), e);
        }
    }

    private Conversation findOrCreate(EmailInboundEvent event, String tenantId, String contactId, String targetInboxId) {
        if (event.getInReplyTo() != null && !event.getInReplyTo().isBlank()) {
            Optional<Conversation> existing = conversationRepository.findByEmailThreadId(event.getInReplyTo());
            if (existing.isPresent()) {
                Conversation conv = existing.get();
                if (event.getMessageId() != null && !event.getMessageId().isBlank()) {
                    conv.setEmailThreadId(event.getMessageId());
                    conversationRepository.save(conv);
                }
                return conv;
            }
        }

        System.out.println("Email: from:"+event.getFrom()+"fromAddress:"+event.getFromAddress()+"to:"+event.getTo()+"subject"+event.getSubject()+"messageId"+event.getMessageId()+"content"+event.getTextBody());
        List<Conversation> activeEmailConvs = conversationRepository
                .findActiveConversationsByContactIdAndChannelType(contactId, "EMAIL");

        if (!activeEmailConvs.isEmpty()) {
            Conversation activeConv = activeEmailConvs.get(0);
            if (event.getMessageId() != null && !event.getMessageId().isBlank()) {
                activeConv.setEmailThreadId(event.getMessageId());
                conversationRepository.save(activeConv);
            }
            return activeConv;
        }

        // 3. Nếu không có cuộc trò chuyện EMAIL nào đang mở -> TẠO MỚI Conversation EMAIL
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
                .lastMessageSentAt(LocalDateTime.now(ZoneOffset.UTC))
                .createdAt(LocalDateTime.now(ZoneOffset.UTC))
                .updatedAt(LocalDateTime.now(ZoneOffset.UTC))
                .unreadCount(0)
                .build();

        return conversationRepository.save(conv);
    }

    private String cleanName(String raw) {
        if (raw == null || raw.isBlank()) return "Unknown";
        String cleaned = raw;
        if (cleaned.contains("<")) {
            cleaned = cleaned.substring(0, cleaned.indexOf('<')).trim();
        }
        cleaned = cleaned.replaceAll("^\"|\"$", "").trim();
        return cleaned.isBlank() ? raw : cleaned;
    }
}
