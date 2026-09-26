package iuh.fit.notificationservice.dto.response;

import java.time.LocalDateTime;

/**
 * Tình trạng một mailbox đã kết nối, dành cho khu vực quản trị. Cố tình bỏ mọi trường bí mật của
 * MailboxConnection: encryptedAccessToken, encryptedRefreshToken, encryptedImapPassword,
 * smtpPassword. Chỉ giữ thứ giải thích được sự cố.
 *
 * @param tokenExpiresAt  hạn của access token OAuth; đã qua mốc này là nguyên nhân hay gặp nhất
 *                        khiến mail ngừng về mà không có thông báo nào
 * @param channelActive   mailbox có đang gắn với một kênh đang bật hay không
 */
public record InternalMailboxDiagnosticsResponse(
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
