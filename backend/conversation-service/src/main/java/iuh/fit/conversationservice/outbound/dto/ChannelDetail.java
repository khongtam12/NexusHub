package iuh.fit.conversationservice.outbound.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Map;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class ChannelDetail {
    private String id;
    private String tenantId;
    private String channelType;
    private String displayName;
    private Map<String, Object> config;
    private Boolean isActive;

    public String mailboxEmail() {
        if (config == null) {
            return null;
        }
        Object value = config.get("mailboxEmail");
        if (value == null || value.toString().isBlank()) {
            value = config.get("email");
        }
        return value == null || value.toString().isBlank() ? null : value.toString().trim();
    }
}
