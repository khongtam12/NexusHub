package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailInboundEvent {
    private String provider;       // GMAIL | MICROSOFT_GRAPH | IMAP
    private String tenantId;
    private String channelId;
    private String mailboxConnectionId;
    private String mailboxEmail;   // mailbox đang được sync
    private String from;          // raw: "John <john@example.com>"
    private String fromAddress;   // normalized: "john@example.com"
    private String to;            // workspace email address
    private String subject;
    private String textBody;
    private String htmlBody;
    private String messageId;     // <abc@gmail.com> – track thread
    private String threadId;       // Gmail threadId / Graph conversation id
    private String inReplyTo;     // <original@...> nếu là reply
    private Instant receivedAt;
    private String adapterSource; // "IMAP" | "MAILGUN"
    private String rawEmailStorageKey;
    private String rawEmailUrl;
    private String references;
    private List<EmailAttachmentDto> attachments;
}
