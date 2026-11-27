package iuh.fit.workspaceservice.dto.response;

import java.util.List;

public record AdminGlobalDiagnosticsResponse(
        List<AdminGlobalDiagnosticsItem> items,
        int page,
        int size,
        long totalElements,
        int totalPages,
        long totalConnections,
        long issueCount,
        long totalChannels,
        long activeChannels,
        long totalMailboxes,
        long connectedMailboxes,
        int partialFailures,
        List<String> availableProviders) {
}

