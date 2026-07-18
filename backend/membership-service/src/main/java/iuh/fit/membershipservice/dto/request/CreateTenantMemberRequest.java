package iuh.fit.membershipservice.dto.request;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateTenantMemberRequest {
    private String tenantId;
    private String userId;
    private LocalDateTime joinedAt;
}
