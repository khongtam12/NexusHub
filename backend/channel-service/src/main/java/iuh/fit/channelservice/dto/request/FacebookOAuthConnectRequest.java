package iuh.fit.channelservice.dto.request;

import lombok.*;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FacebookOAuthConnectRequest {
    private String selectionToken;
    private String pageId;
}
