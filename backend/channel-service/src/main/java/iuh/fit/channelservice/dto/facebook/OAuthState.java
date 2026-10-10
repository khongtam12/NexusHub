package iuh.fit.channelservice.dto.facebook;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
public  class OAuthState {
    private String tenantId;
    private String targetInboxId;
    /** Present only when OAuth refreshes credentials for an existing Facebook channel. */
    private String channelId;
    private String popupOrigin;
    private Long issuedAt;
}
