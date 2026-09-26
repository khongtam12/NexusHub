package iuh.fit.identityservice.dto.event;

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
    /** Tên của OtpPurpose; notification-service chọn template theo trường này. */
    private String purpose;

}
