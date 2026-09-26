package iuh.fit.identityservice.repository;

import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.util.EmailNormalizer;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface OtpVerificationRepository extends JpaRepository<OtpVerification, String> {
    Optional<OtpVerification> findTopByEmailAndIsUsedFalseOrderByExpiryTimeDesc(String email);

    /** Không phân biệt hoa/thường: OTP của tài khoản cũ có thể đã lưu theo kiểu chữ cũ. */
    default Optional<OtpVerification> findByEmailAndOtpCodeAndIsUsedFalse(String email, String otpCode,
                                                                          OtpPurpose purpose) {
        String normalized = EmailNormalizer.normalize(email);
        return normalized == null ? Optional.empty() : findActiveByNormalizedEmail(normalized, otpCode, purpose);
    }

    @Query("select o from OtpVerification o where lower(o.email) = :email and o.otpCode = :otpCode"
            + " and o.isUsed = false and o.purpose = :purpose")
    Optional<OtpVerification> findActiveByNormalizedEmail(@Param("email") String email,
                                                          @Param("otpCode") String otpCode,
                                                          @Param("purpose") OtpPurpose purpose);

    /** Mã chưa dùng mới nhất trước, kể cả mã đã hết hạn — bên gọi tự kiểm hạn. */
    @Query("select o from OtpVerification o where lower(o.email) = :email and o.purpose = :purpose"
            + " and o.isUsed = false order by o.createdAt desc")
    List<OtpVerification> findUnusedByPurposeNewestFirst(@Param("email") String normalizedEmail,
                                                         @Param("purpose") OtpPurpose purpose);

    @Modifying
    @Query("update OtpVerification o set o.isUsed = true where lower(o.email) = :email"
            + " and o.purpose = :purpose and o.isUsed = false")
    int invalidateUnused(@Param("email") String normalizedEmail, @Param("purpose") OtpPurpose purpose);
}
