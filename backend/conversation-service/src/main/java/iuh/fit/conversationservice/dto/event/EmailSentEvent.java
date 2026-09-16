package iuh.fit.conversationservice.dto.event;


import iuh.fit.conversationservice.dto.request.EmailReplyAttachment;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailSentEvent {

    private String eventId;
    private String outboundEventId;

    private String tenantId;
    private String conversationId;
    private String senderId;
    private String mailboxConnectionId;
    private String mailboxEmail;

    private List<String> to;
    private List<String> cc;
    private List<String> bcc;

    private String subject;
    private String textBody;
    private String htmlBody;

    private String inReplyTo;
    private String references;
    private String replyToMessageId;

    private List<EmailAttachmentDto> attachments;

    private String provider;
    private String providerMessageId;
    private Instant sentAt;
}
