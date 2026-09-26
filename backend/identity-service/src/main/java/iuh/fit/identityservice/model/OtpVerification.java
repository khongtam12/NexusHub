package iuh.fit.identityservice.model;

import iuh.fit.identityservice.model.converter.OtpPurposeConverter;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "otp_verifications")
public class OtpVerification {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private String id;

    @Column(nullable = false, length = 255)
    private String email;

    @Column(nullable = false, length = 6)
    private String otpCode;

    @Column(nullable = false)
    private LocalDateTime expiryTime;

    @Builder.Default
    private boolean isUsed = false;

    // Ba cột dưới được thêm khi bảng đã có dữ liệu, mà ddl-auto=update chỉ ADD COLUMN: đặt NOT NULL
    // thì Postgres từ chối và service không khởi động được. Hàng cũ mang null ở cả ba cột.

    /** Null ở hàng cũ nghĩa là không thuộc luồng nào, nên không luồng nào chấp nhận. */
    @Convert(converter = OtpPurposeConverter.class)
    @Column(length = 32)
    private OtpPurpose purpose;

    /** Chỉ luồng đặt lại mật khẩu đếm; null coi như 0. */
    private Integer failedAttempts;

    private LocalDateTime createdAt;
}
