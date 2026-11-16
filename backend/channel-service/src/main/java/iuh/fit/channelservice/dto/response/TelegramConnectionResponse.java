package iuh.fit.channelservice.dto.response;

import lombok.*;

/**
 * Tình trạng kết nối của một kênh Telegram, để UI hiển thị và để người dùng biết
 * vì sao bot không nhận được tin nhắn.
 */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TelegramConnectionResponse {

    private String channelId;

    /** Username của bot, không kèm @. */
    private String botUsername;

    /** true khi webhook Telegram đang trỏ đúng vào URL của kênh này. */
    private boolean connected;

    /** URL webhook Telegram đang giữ (rỗng nếu bot chưa gắn webhook nào). */
    private String webhookUrl;

    /** URL mà hệ thống mong đợi - lệch nhau nghĩa là cần đăng ký lại. */
    private String expectedWebhookUrl;

    /** Số update Telegram đang xếp hàng chờ gửi, cao bất thường là dấu hiệu hỏng. */
    private Integer pendingUpdateCount;

    /** Lý do Telegram gọi hụt lần gần nhất, lấy nguyên văn từ Bot API. */
    private String lastErrorMessage;

    /** Unix time (giây) của lỗi trên, để UI nói được lỗi xảy ra lúc nào. */
    private Long lastErrorDate;

    /**
     * true khi {@code lastErrorMessage} có từ trước lần đăng ký webhook gần nhất.
     * Telegram không tự xoá lỗi cũ khi gọi lại thành công, nên nếu không phân biệt
     * thì một sự cố đã khắc phục xong sẽ hiện đỏ trên UI vĩnh viễn.
     */
    private boolean lastErrorStale;

    /**
     * Lỗi của chính hệ thống khi xử lý update Telegram gần nhất (contact-service
     * chết, message-service từ chối...). Webhook luôn trả 200 nên Telegram không
     * biết gì về loại lỗi này - đây là chỗ duy nhất nhìn thấy nó.
     */
    private String lastInboundErrorMessage;
    public String getLastInboundErrorMessage() {
        return lastInboundErrorMessage == null || lastInboundErrorMessage.isBlank() ? null
                : "The channel could not process an incoming message. Please check the connection or contact support.";
    }

    /** Unix time (giây) của lỗi xử lý nói trên. */
    private Long lastInboundErrorAt;

    /** Mô tả ngắn cho người dùng cuối. */
    private String message;
}
