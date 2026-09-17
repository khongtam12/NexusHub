package iuh.fit.channelservice.dto.request;

import lombok.Data;

import java.util.Map;

@Data
public class UpdateTenantChannelSettingsRequest {
    private Map<String, Object> settings;
}
