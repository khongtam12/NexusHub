package iuh.fit.conversationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailSendFailedEvent {

    private String eventId;
    private String outboundEventId;
    private String tenantId;
    private String conversationId;
    private String senderId;
    private String mailboxConnectionId;
    private String reason;
    private Instant failedAt;
}
