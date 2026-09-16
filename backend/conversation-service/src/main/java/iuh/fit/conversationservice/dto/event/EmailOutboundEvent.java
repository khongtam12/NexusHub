package iuh.fit.conversationservice.dto.event;


import iuh.fit.conversationservice.dto.request.EmailReplyAttachment;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class EmailOutboundEvent {

    private String eventId;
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

    private List<EmailReplyAttachment> attachments;
}
