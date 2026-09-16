package iuh.fit.workspaceservice.dto.response;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantMemberResponse {
    private String id;
    private String tenantId;
    private String userId;
    private String role;
    private String status;
    private LocalDateTime joinedAt;
}
