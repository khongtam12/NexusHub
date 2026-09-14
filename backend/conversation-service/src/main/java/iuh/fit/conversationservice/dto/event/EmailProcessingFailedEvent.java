package iuh.fit.conversationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailProcessingFailedEvent {

    private String eventId;
    private String tenantId;
    private String mailboxEmail;
    private String messageId;
    private String conversationId;
    private String source;
    private String reason;

    private List<String> storageKeys;
    private String occurredAt;
}
