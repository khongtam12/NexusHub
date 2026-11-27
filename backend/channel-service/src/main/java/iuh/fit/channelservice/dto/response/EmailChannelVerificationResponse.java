package iuh.fit.channelservice.dto.response;

import iuh.fit.channelservice.model.ChannelType;
import lombok.*;

import java.util.Map;
import java.util.HashMap;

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
    private ChannelType channelType;
    private String displayName;
    private Map<String, Object> config;
    /** Only settings needed by conversation-service to create inbound tickets. */
    public Map<String, Object> getConfig() {
        if (config == null) return null;
        Map<String, Object> safe = new HashMap<>();
        Object convert = config.get("convertToTickets");
        if (convert instanceof Boolean || convert instanceof String) safe.put("convertToTickets", convert);
        Object ticketType = config.get("defaultTicketType");
        if (ticketType instanceof String) safe.put("defaultTicketType", ticketType);
        return safe;
    }
    private Boolean isActive;
}
