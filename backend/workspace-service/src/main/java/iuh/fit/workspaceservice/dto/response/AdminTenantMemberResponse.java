package iuh.fit.workspaceservice.dto.response;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalDateTime;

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
