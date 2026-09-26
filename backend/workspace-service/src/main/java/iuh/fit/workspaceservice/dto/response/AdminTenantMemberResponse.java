package iuh.fit.workspaceservice.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

/** Ánh xạ phần cần dùng của TeammateResponse bên membership-service. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdminTenantMemberResponse(
        String id,
        String userId,
        String name,
        String email,
        String role,
        String status,
        LocalDateTime joinedAt) {
}
