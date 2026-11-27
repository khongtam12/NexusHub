package iuh.fit.channelservice.dto.response;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FacebookConnectionResponse {
    private String channelId;
    private String pageId;
    private boolean configured;
    private boolean active;
    private String webhookUrl;
    private String verifyToken;
    private String lastInboundErrorMessage;
    public String getLastInboundErrorMessage() {
        return lastInboundErrorMessage == null || lastInboundErrorMessage.isBlank() ? null
                : "The channel could not process an incoming message. Please check the connection or contact support.";
    }
    private Long lastInboundErrorAt;
    private String message;
}
