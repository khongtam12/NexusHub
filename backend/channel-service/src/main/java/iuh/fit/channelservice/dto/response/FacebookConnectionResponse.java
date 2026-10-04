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
    private Long lastInboundErrorAt;
    private String message;
}
