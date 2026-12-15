package iuh.fit.workspaceservice.dto.response;

public record QuotaViolation(
                String quotaKey,
                String label,
                long currentUsage,
                long targetLimit,
                long excess,
                String unit) {
}
