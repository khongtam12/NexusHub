package iuh.fit.channelservice.dto.response;

import com.fasterxml.jackson.annotation.JsonProperty;
import iuh.fit.channelservice.model.ChannelType;
import lombok.*;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChannelResponse {
    private String id;
    private String tenantId;
    private ChannelType channelType;
    private String displayName;
    private Map<String, Object> config;
    private Boolean isActive;
    private String brandId;
    private String embedScriptSnippet;
    @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
    private WidgetAvailability availability;
}
