package iuh.fit.conversationservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TeammateClientResponse {
    private String id;
    private String tenantId;
    private String userId;
    private String agentId;
    private String name;
    private String email;
    private String avatarUrl;
}
