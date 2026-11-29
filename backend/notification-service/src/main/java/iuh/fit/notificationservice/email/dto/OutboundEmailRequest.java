package iuh.fit.notificationservice.email.dto;

import iuh.fit.notificationservice.dto.event.EmailAttachmentDto;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class OutboundEmailRequest {

    private String mailboxConnectionId;
    private String tenantId;
    private String conversationId;

    private List<String> to;
    private List<String> cc;
    private List<String> bcc;

    private String subject;
    private String textBody;
    private String htmlBody;

    private String inReplyTo;
    private String references;
    private boolean autoSubmitted;

    private List<EmailAttachmentDto> attachments;

}
