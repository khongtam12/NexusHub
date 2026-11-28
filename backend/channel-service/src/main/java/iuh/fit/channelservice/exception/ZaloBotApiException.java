package iuh.fit.channelservice.exception;

import lombok.Getter;

@Getter
public class ZaloBotApiException extends ChannelApiException {

    private final Integer zaloErrorCode;

    public ZaloBotApiException(String message, Integer zaloErrorCode) {
        super(message, semanticCode(zaloErrorCode), null);
        this.zaloErrorCode = zaloErrorCode;
    }

    public ZaloBotApiException(String message, Throwable cause) {
        super(message, cause);
        this.zaloErrorCode = null;
    }

    public static ZaloBotApiException fromResponse(String method, Integer zaloErrorCode, String description) {
        String reason = reasonOf(zaloErrorCode);
        String detail = description != null && !description.isBlank() ? description : "không rõ nguyên nhân";
        String message = reason != null
                ? reason + " (Zalo " + zaloErrorCode + ": " + detail + ")"
                : "Zalo Bot từ chối yêu cầu " + method + ": " + detail;
        return new ZaloBotApiException(message, zaloErrorCode);
    }

    static Integer semanticCode(Integer zaloErrorCode) {
        if (zaloErrorCode == null) {
            return null;
        }
        return switch (zaloErrorCode) {
            case 401 -> 401;
            case 403, 408, 503 -> 503;
            case 400, 404, 410, 422, 423, 424, 425, 428, 429, 431, 432, 433 -> 400;
            default -> zaloErrorCode >= 500 ? 503 : 400;
        };
    }

    private static String reasonOf(Integer zaloErrorCode) {
        if (zaloErrorCode == null) {
            return null;
        }
        return switch (zaloErrorCode) {
            case 401 -> "Token của bot Zalo không hợp lệ hoặc đã bị reset";
            case 410 -> "Không tìm thấy người nhận trên Zalo";
            case 422 -> "Bot Zalo không được phép nhắn cho khách này";
            case 423 -> "Nội dung chứa từ bị Zalo chặn";
            case 424 -> "Zalo không nhận ảnh này";
            case 429 -> "Bot Zalo đã hết hạn mức tin trong tháng";
            case 431 -> "Đường dẫn tệp gửi ra Zalo không hợp lệ";
            case 432 -> "Zalo không hỗ trợ định dạng tệp này";
            case 433 -> "Tệp vượt quá dung lượng Zalo cho phép";
            case 503 -> "Zalo Bot đang bảo trì";
            default -> null;
        };
    }
}
