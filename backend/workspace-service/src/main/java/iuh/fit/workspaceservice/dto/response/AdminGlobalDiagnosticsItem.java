package iuh.fit.workspaceservice.dto.response;

import java.time.Instant;

public record AdminGlobalDiagnosticsItem(
        String id,
        String tenantId,
        String tenantName,
        String type,
        String name,
        String provider,
        String status,
        boolean hasIssue,
        String issueSeverity,
        String issueMessage,
        Instant issueAt) {
}

