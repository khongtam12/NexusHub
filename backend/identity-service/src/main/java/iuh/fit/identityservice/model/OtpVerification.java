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

    @Convert(converter = OtpPurposeConverter.class)
    @Column(length = 32)
    private OtpPurpose purpose;

    private Integer failedAttempts;

    private LocalDateTime createdAt;
}
