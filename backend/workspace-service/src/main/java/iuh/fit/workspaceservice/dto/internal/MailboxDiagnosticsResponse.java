package iuh.fit.workspaceservice.dto.internal;

import java.time.LocalDateTime;

/** Khớp InternalMailboxDiagnosticsResponse của notification-service. */
public record MailboxDiagnosticsResponse(
        String id,
        String provider,
        String mailboxEmail,
        String displayName,
        String status,
        LocalDateTime tokenExpiresAt,
        String inboundProvider,
        String outboundProvider,
        String channelId,
        Boolean channelActive,
        String imapHost,
        Integer imapPort,
        String smtpHost,
        Integer smtpPort,
        LocalDateTime createdAt,
        LocalDateTime updatedAt) {
}
