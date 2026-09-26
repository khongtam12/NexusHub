package iuh.fit.identityservice.dto.response;

import java.util.Map;

public record AdminUserStatsResponse(
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byRole,
        long createdLast7Days,
        long createdLast30Days) {
}
