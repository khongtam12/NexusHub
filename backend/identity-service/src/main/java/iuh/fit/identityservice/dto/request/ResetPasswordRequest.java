package iuh.fit.identityservice.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;

// message là tên ErrorCode: GlobalExceptionHandler dịch nó thành mã lỗi + thông điệp tương ứng.
@Getter
@Setter
public class ResetPasswordRequest {
    @NotBlank(message = "INVALID_OTP")
    @Email(message = "INVALID_OTP")
    private String email;

    @NotBlank(message = "INVALID_OTP")
    @Size(min = 6, max = 6, message = "INVALID_OTP")
    private String otpCode;

    @NotBlank(message = "INVALID_PASSWORD")
    @Size(min = 8, message = "INVALID_PASSWORD")
    private String newPassword;
}
