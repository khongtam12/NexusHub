package iuh.fit.workspaceservice.dto.response;

import iuh.fit.workspaceservice.dto.internal.ChannelDiagnosticsResponse;
import iuh.fit.workspaceservice.dto.internal.MailboxDiagnosticsResponse;

import java.util.List;

/**
 * Tình trạng kết nối kênh của một tenant, gộp từ hai service.
 *
 * Mỗi nguồn có cờ unavailable riêng, không gộp chung: một service chết không được làm mất dữ
 * liệu của service còn lại. Danh sách rỗng khi đó là "không đọc được", không phải "không có kênh".
 *
 * Cố ý KHÔNG có lịch sử gửi tin: dữ liệu gửi ra chỉ tồn tại cho Telegram và không gắn được vào
 * tenant, còn kết quả gửi email thì không được lưu ở đâu cả. Khối này trả lời "kênh có kết nối
 * được không", không trả lời "một tin nhắn cụ thể có tới không".
 */
public record AdminTenantDiagnosticsResponse(
        List<ChannelDiagnosticsResponse> channels,
        boolean channelsUnavailable,
        List<MailboxDiagnosticsResponse> mailboxes,
        boolean mailboxesUnavailable) {
}
