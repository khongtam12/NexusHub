package iuh.fit.channelservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstagramConnectionResponse {
    private String channelId;
    private String igUserId;
    private String username;
    private String status;
    private String expectedWebhookUrl;
    private boolean webhookSubscribed;
    private Long tokenExpiresAt;
    private Long connectedAt;
    private String lastInboundError;
    private Long lastInboundErrorAt;
}

