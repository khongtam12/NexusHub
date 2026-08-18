package iuh.fit.channelservice.dto.request;


import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateChannelRequest {
    private String displayName;
    private String domain;
    private String targetInboxId;
    private Map<String, Object> config;
    private Boolean isActive;
}
