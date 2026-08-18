package iuh.fit.channelservice.dto.request;

import iuh.fit.channelservice.model.ChannelType;
import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateChannelRequest {
    private String tenantId;
    private ChannelType channelType;
    private String displayName;
    private String domain;
    private String targetInboxId;
    private Map<String, Object> config;
}
