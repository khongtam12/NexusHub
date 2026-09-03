package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailInboundEvent {
    private String from;          // raw: "John <john@example.com>"
    private String fromAddress;   // normalized: "john@example.com"
    private String to;            // workspace email address
    private String subject;
    private String textBody;
    private String htmlBody;
    private String messageId;     // <abc@gmail.com> – track thread
    private String inReplyTo;     // <original@...> nếu là reply
    private Instant receivedAt;
    private String adapterSource; // "IMAP" | "MAILGUN"
}
