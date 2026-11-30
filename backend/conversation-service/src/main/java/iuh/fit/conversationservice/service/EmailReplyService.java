package iuh.fit.conversationservice.service;

import iuh.fit.conversationservice.client.ChannelClient;
import iuh.fit.conversationservice.client.NotificationClient;
import iuh.fit.conversationservice.dto.event.EmailOutboundEvent;
import iuh.fit.conversationservice.dto.request.EmailReplyRequest;
import iuh.fit.conversationservice.dto.response.EmailChannelStatusResponse;
import iuh.fit.conversationservice.dto.response.MailboxResponse;
import iuh.fit.conversationservice.model.Conversation;
import iuh.fit.conversationservice.repository.ConversationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
public class EmailReplyService {
    private final ConversationRepository conversationRepository;
    private final ChannelClient channelClient;
    private final NotificationClient notificationClient;
    private final RabbitTemplate rabbitTemplate;
    private final EmailAttachmentKeyPolicy attachmentKeyPolicy;

    public EmailOutboundEvent replyEmail(String conversationId, EmailReplyRequest request) {
        Conversation conversation = conversationRepository.findById(conversationId)
                .orElseThrow(() -> new IllegalArgumentException("conversation not found"));

        if (conversation.getId() == null
                || conversation.getMailboxConnectionId() == null
                || conversation.getMailboxConnectionId().isBlank()) {
            throw new IllegalArgumentException("conversation has no email channel");

        }
        MailboxResponse mailboxResponse = notificationClient.getMailboxById(
                conversation.getMailboxConnectionId(),
                conversation.getTenantId()
        );
        if(mailboxResponse==null){
            throw new IllegalArgumentException("Mailbox connection is missing");
        }

        EmailChannelStatusResponse channelStatus = channelClient
                .getEmailChannelStatus(
                        conversation.getTenantId(),
                        mailboxResponse.getMailboxEmail(),
                        conversation.getInbox() != null ? conversation.getInbox().getId() : null
                )
                .getBody();
        if (channelStatus == null || !Boolean.TRUE.equals(channelStatus.getCanSend())) {
            String reason = channelStatus != null && channelStatus.getReason() != null
                    ? channelStatus.getReason()
                    : "Email channel is not active";
            throw new IllegalArgumentException(reason);
        }

        log.info("[EMAIL_REPLY] conversationId={} tenantId={} channelId={} mailboxEmail={} mailboxConnectionId={} provider={}",
                conversationId,
                conversation.getTenantId(),
                mailboxResponse.getChannelId(),
                conversation.getEmailMailbox(),
                mailboxResponse.getId(),
                mailboxResponse.getProvider());
        if (request.getInReplyTo() == null || request.getInReplyTo().isBlank()) {
            log.warn("[EMAIL_REPLY] Missing In-Reply-To conversationId={} replyToMessageId={}",
                    conversationId,
                    request.getReplyToMessageId());
        }
        EmailOutboundEvent event =
                EmailOutboundEvent.builder()
                        .eventId(
                                UUID.randomUUID().toString()
                        )
                        .tenantId(
                                conversation.getTenantId()
                        )
                        .conversationId(conversationId)
                        .senderId(request.getSenderId())
                        .mailboxConnectionId(
                                mailboxResponse.getId()
                        )
                        .mailboxEmail(mailboxResponse.getMailboxEmail())
                        .to(request.getTo())
                        .cc(request.getCc())
                        .bcc(request.getBcc())
                        .subject(request.getSubject() != null ? request.getSubject() : "")
                        .textBody(request.getTextBody())
                        .htmlBody(request.getHtmlBody())
                        .inReplyTo(request.getInReplyTo())
                        .references(request.getReferences())
                        .replyToMessageId(request.getReplyToMessageId())
                        .attachments(attachmentKeyPolicy.replyAttachments(
                                conversation.getTenantId(), request.getAttachments()))
                        .build();

        rabbitTemplate.convertAndSend(
                "email.outbound",
                event
        );
return event;

    }
}
