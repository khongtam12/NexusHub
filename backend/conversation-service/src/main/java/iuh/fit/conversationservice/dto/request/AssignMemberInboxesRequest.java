package iuh.fit.conversationservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AssignMemberInboxesRequest {
    private String primaryInbox;
    private String secondaryInbox;
    private String agentId;
    private String tenantId;
}
