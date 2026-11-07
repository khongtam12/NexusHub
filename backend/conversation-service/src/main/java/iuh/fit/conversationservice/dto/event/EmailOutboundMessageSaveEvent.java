package iuh.fit.conversationservice.dto.event;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class EmailOutboundMessageSaveEvent {

    private String eventId;
    private String tenantId;
    private String conversationId;
    private String senderId;

    private String providerMessageId;
    private String mailboxConnectionId;
    private String mailboxEmail;

    private String subject;
    private String textBody;
    private String htmlBody;
    private String inReplyTo;
    private String references;
    private String replyToMessageId;

    private List<EmailAttachmentDto> attachments;

    private Instant sentAt;
    private String senderType;
    private String senderName;
}
