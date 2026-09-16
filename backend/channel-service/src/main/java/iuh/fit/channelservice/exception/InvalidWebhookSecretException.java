package iuh.fit.channelservice.exception;

/**
 * Request tới webhook không mang đúng secret token của kênh.
 *
 * Tách khỏi các lỗi xử lý khác vì đây là lỗi xác thực, không phải dấu hiệu pipeline
 * hỏng: endpoint webhook là public nên bất kỳ ai biết channelId cũng gọi được, và
 * nếu ghi nhận nó như sự cố của kênh thì một request giả mạo cũng đủ làm UI báo đỏ
 * vĩnh viễn và ghi DB mỗi lần bị gọi.
 */
public class InvalidWebhookSecretException extends RuntimeException {

    public InvalidWebhookSecretException(String message) {
        super(message);
    }
}
