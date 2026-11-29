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
public class CampaignDeliveryFailedEvent {

    private String eventId;
    private String messageId;
    private String conversationId;
    private String tenantId;
    private String senderId;
    private String reasonCode;
    private String reason;
    private Instant failedAt;
}
