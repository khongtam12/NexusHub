package iuh.fit.conversationservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class SyncMemberInboxesRequest {
    private String tenantId;
    private List<String> inboxIds;
}

