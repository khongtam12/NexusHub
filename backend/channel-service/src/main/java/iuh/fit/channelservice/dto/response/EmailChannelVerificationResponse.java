package iuh.fit.channelservice.dto.response;

import iuh.fit.channelservice.model.ChannelType;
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
    private ChannelType channelType;
    private String displayName;
    private Map<String, Object> config;
    private Boolean isActive;
}
