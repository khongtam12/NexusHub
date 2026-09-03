package iuh.fit.conversationservice.dto.response;

import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChannelEmailResponse {
    private String id;
    private String tenantId;
    private String channelType;
    private String displayName;
    private Map<String, Object> config;
    private Boolean isActive;
}
