package iuh.fit.channelservice.dto.request;

import lombok.*;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FacebookOAuthStartRequest {
    private String targetInboxId;
    private String popupOrigin;
    /** Server-controlled for reconnect flows; regular create OAuth must leave this empty. */
    private String channelId;
}
