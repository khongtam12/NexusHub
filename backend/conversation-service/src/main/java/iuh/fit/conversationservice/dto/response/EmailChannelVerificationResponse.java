package iuh.fit.conversationservice.dto.response;

import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EmailChannelVerificationResponse {
    private String channelId;
    private Boolean valid;
    private String tenantId;
    private String targetInboxId;
    private String channelType;
    private String displayName;
    private Map<String, Object> config;
    private Boolean isActive;
}
