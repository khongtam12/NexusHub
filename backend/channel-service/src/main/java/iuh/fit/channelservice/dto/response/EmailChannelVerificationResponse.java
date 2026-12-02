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
    public Map<String, Object> getConfig() {
        if (config == null) return null;
        Map<String, Object> safe = new HashMap<>();
        Object convert = config.get("convertToTickets");
        if (convert instanceof Boolean || convert instanceof String) safe.put("convertToTickets", convert);
        Object ticketType = config.get("defaultTicketType");
        if (ticketType instanceof String) safe.put("defaultTicketType", ticketType);
        Object closedPolicy = config.get("replyClosedConversationPolicy");
        if (closedPolicy instanceof String) safe.put("replyClosedConversationPolicy", closedPolicy);
        Object splitSubject = config.get("splitConversationsOnSubjectChange");
        if (splitSubject instanceof Boolean || splitSubject instanceof String) safe.put("splitConversationsOnSubjectChange", splitSubject);
        return safe;
    }
    private Boolean isActive;
}
