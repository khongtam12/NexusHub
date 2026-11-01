package iuh.fit.membershipservice.dto.response;

import java.time.LocalDateTime;

public record OwnerEventResponse(
        String id,
        String action,
        String actorName,
        String targetName,
        LocalDateTime createdAt) {
}
