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

    private String providerMessageId;
    private String mailboxConnectionId;
    private String mailboxEmail;

    private String subject;
    private String textBody;
    private String htmlBody;

    private List<EmailAttachmentDto> attachments;

    private Instant sentAt;
    private String senderType;
}
