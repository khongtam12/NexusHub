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
}
