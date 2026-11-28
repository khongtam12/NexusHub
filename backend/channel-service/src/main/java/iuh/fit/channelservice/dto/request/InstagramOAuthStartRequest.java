package iuh.fit.channelservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class InstagramOAuthStartRequest {
    private String targetInboxId;
    private String popupOrigin;
    private String channelId;
}

