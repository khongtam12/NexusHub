package iuh.fit.notificationservice.dto.event;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SendOtpEvent {
    private String email;
    private String otpCode;
    private String name;
    /**
     * EMAIL_VERIFICATION hoặc PASSWORD_RESET (OtpPurpose của identity-service). Null khi
     * identity-service còn chạy bản cũ chưa gửi trường này — coi là xác minh đăng ký.
     */
    private String purpose;
}
