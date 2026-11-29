package iuh.fit.channelservice.dto.event;

import lombok.*;

import java.time.Instant;

@Getter
@Setter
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
