package iuh.fit.channelservice.dto.response;

import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Tình trạng một kênh, dành cho khu vực quản trị. Chỉ mang dữ liệu chẩn đoán — không có bot
 * token, mật khẩu SMTP hay bất kỳ phần nào của cột config ngoài lỗi inbound gần nhất.
 *
 * @param deletedAt         khác null nghĩa là kênh đã xoá mềm, không còn dùng
 * @param lastInboundError  lỗi nhận tin gần nhất; chỉ kênh TELEGRAM mới ghi trường này
 */
public record InternalChannelDiagnosticsResponse(
        String id,
        String channelType,
        String displayName,
        boolean active,
        LocalDateTime deletedAt,
        String lastInboundError,
        Instant lastInboundErrorAt) {
}
