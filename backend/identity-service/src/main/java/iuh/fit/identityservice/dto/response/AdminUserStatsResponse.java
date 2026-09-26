package iuh.fit.identityservice.dto.response;

import java.util.Map;

/**
 * createdLast7Days/createdLast30Days chỉ tính bản ghi có createdAt: tài khoản cũ trước khi thêm cột
 * để trống nên không nằm trong hai số này, nhưng vẫn nằm trong total và byStatus/byRole.
 */
public record AdminUserStatsResponse(
        long total,
        Map<String, Long> byStatus,
        Map<String, Long> byRole,
        long createdLast7Days,
        long createdLast30Days) {
}
