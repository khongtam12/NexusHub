package iuh.fit.identityservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreateTenantMemberRequest {
    private String tenantId;
    private String userId;
    private LocalDateTime joinedAt;
}
