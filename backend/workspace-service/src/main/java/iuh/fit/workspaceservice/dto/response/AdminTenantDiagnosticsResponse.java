package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.internal.MailboxDiagnosticsResponse;

import java.util.List;

public record AdminTenantDiagnosticsResponse(
        List<ChannelDiagnosticsResponse> channels,
        boolean channelsUnavailable,
        List<MailboxDiagnosticsResponse> mailboxes,
        boolean mailboxesUnavailable) {
}
