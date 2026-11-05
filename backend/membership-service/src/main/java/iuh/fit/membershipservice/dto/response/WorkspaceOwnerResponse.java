package iuh.fit.membershipservice.dto.response;

import java.time.LocalDateTime;

public record WorkspaceOwnerResponse(
        String memberId,
        String userId,
        String name,
        String email,
        String avatarUrl,
        String status,
        LocalDateTime joinedAt) {
}
