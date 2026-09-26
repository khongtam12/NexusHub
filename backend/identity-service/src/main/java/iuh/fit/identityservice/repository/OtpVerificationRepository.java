package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.util.EmailNormalizer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface OtpVerificationRepository extends JpaRepository<OtpVerification, String> {
    Optional<OtpVerification> findTopByEmailAndIsUsedFalseOrderByExpiryTimeDesc(String email);

    /** Không phân biệt hoa/thường: OTP của tài khoản cũ có thể đã lưu theo kiểu chữ cũ. */
    default Optional<OtpVerification> findByEmailAndOtpCodeAndIsUsedFalse(String email, String otpCode) {
        String normalized = EmailNormalizer.normalize(email);
        return normalized == null ? Optional.empty() : findActiveByNormalizedEmail(normalized, otpCode);
    }

    @Query("select o from OtpVerification o where lower(o.email) = :email and o.otpCode = :otpCode and o.isUsed = false")
    Optional<OtpVerification> findActiveByNormalizedEmail(@Param("email") String email, @Param("otpCode") String otpCode);
}
