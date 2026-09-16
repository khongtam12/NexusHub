package iuh.fit.conversationservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConversationRequest {
    private String tenantId;
    private String channelType;
    private String channelId;
    private String assignedAgentId;
    private String contactId;
}
