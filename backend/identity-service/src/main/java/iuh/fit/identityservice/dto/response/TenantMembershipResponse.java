package iuh.fit.identityservice.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/** Ánh xạ phần cần dùng của TenantMember bên membership-service. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record TenantMembershipResponse(
        String id,
        String tenantId,
        String role,
        String status,
        LocalDateTime joinedAt) {
}
