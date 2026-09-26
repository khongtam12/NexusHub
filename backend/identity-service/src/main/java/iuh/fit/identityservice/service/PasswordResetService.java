package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.event.SendOtpEvent;
import iuh.fit.identityservice.dto.request.ResetPasswordRequest;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.util.EmailNormalizer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/**
 * Quên mật khẩu bằng mã OTP gửi qua email.
 *
 * Mã đặt lại mật khẩu là thứ đủ để chiếm tài khoản, nên khác mã xác minh đăng ký ở ba điểm:
 * mỗi mã chỉ được nhập sai {@link #MAX_FAILED_ATTEMPTS} lần, phát mã mới thì mã cũ mất hiệu lực,
 * và mỗi email chỉ xin được mã mới sau {@link #RESEND_COOLDOWN}. Gộp lại, trong thời hạn của một
 * mã, kẻ dò chỉ thử được vài chục trên một triệu tổ hợp.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PasswordResetService {

    static final int MAX_FAILED_ATTEMPTS = 5;
    static final Duration CODE_LIFETIME = Duration.ofMinutes(10);
    static final Duration RESEND_COOLDOWN = Duration.ofSeconds(60);

    private final UserRepository userRepository;
    private final OtpVerificationRepository otpRepository;
    private final UserRefreshTokenRepository refreshTokenRepository;
    private final TokenRevocationService tokenRevocationService;
    private final PasswordEncoder passwordEncoder;
    private final RabbitTemplate rabbitTemplate;

    private final SecureRandom random = new SecureRandom();

    /**
     * Không trả gì và không ném lỗi trong mọi trường hợp: email không tồn tại, tài khoản bị khoá hay
     * đang trong thời gian chờ đều trông giống hệt trường hợp đã gửi mã, để đường này không bị dùng
     * để dò email hay trạng thái tài khoản.
     */
    @Transactional
    public void requestReset(String email) {
        Optional<User> found = userRepository.findUserByEmail(email);
        if (found.isEmpty()) {
            return;
        }
        User user = found.get();
        // Không phát mã cho tài khoản bị khoá: đặt lại mật khẩu không được thành đường tự gỡ khoá.
        if (user.getStatus() == UserStatus.SUSPENDED) {
            return;
        }
        if (issuedWithinCooldown(user.getEmail())) {
            return;
        }
        issueCode(user);
    }

    /**
     * Admin gửi mã thay cho user. Không có thời gian chờ vì admin đã phải nhập lý do, và báo lỗi rõ
     * ràng vì admin cần biết vì sao không gửi được — khác với người lạ ở {@link #requestReset}.
     */
    @Transactional
    public void issueForAdmin(User user) {
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.PASSWORD_RESET_TARGET_SUSPENDED);
        }
        issueCode(user);
    }

    /**
     * Không rollback khi ném AppException: lần nhập sai phải được đếm dù request thất bại, nếu không
     * giới hạn số lần thử chỉ tồn tại trên giấy.
     */
    @Transactional(noRollbackFor = AppException.class)
    public void resetPassword(ResetPasswordRequest request) {
        String email = EmailNormalizer.normalize(request.getEmail());
        if (email == null) {
            throw new AppException(ErrorCode.INVALID_OTP);
        }

        // Lấy theo email rồi mới so mã, không tìm theo cặp (email, mã) như verifyOtp: mã sai thì
        // cặp đó không khớp hàng nào, và sẽ không còn chỗ để đếm số lần sai.
        List<OtpVerification> candidates =
                otpRepository.findUnusedByPurposeNewestFirst(email, OtpPurpose.PASSWORD_RESET);
        if (candidates.isEmpty()) {
            throw new AppException(ErrorCode.INVALID_OTP);
        }
        OtpVerification otp = candidates.get(0);
        if (otp.getExpiryTime().isBefore(LocalDateTime.now(ZoneOffset.UTC))) {
            throw new AppException(ErrorCode.INVALID_OTP);
        }

        if (!codesMatch(otp.getOtpCode(), request.getOtpCode())) {
            int failed = (otp.getFailedAttempts() == null ? 0 : otp.getFailedAttempts()) + 1;
            otp.setFailedAttempts(failed);
            if (failed >= MAX_FAILED_ATTEMPTS) {
                otp.setUsed(true);
            }
            otpRepository.save(otp);
            throw new AppException(ErrorCode.INVALID_OTP);
        }

        User user = userRepository.findUserByEmail(email)
                .orElseThrow(() -> new AppException(ErrorCode.INVALID_OTP));
        // Mã có thể đã phát trước khi admin khoá tài khoản. Có mã đúng là đã chứng minh sở hữu email,
        // nên báo rõ lý do cũng không lộ gì cho người lạ.
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }

        otp.setUsed(true);
        otpRepository.save(otp);

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        // Nhận được mã qua email là đã xác minh email, giống nhánh đăng nhập Google.
        if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
            user.setStatus(UserStatus.ACTIVE);
        }
        userRepository.save(user);

        // Người quên mật khẩu có thể chính là người bị lộ mật khẩu: cắt mọi phiên đang mở.
        refreshTokenRepository.revokeAllByUserId(user.getId());
        tokenRevocationService.revokeSessionsIssuedUntilNow(user.getId());
    }

    private boolean issuedWithinCooldown(String email) {
        LocalDateTime threshold = LocalDateTime.now(ZoneOffset.UTC).minus(RESEND_COOLDOWN);
        return otpRepository
                .findUnusedByPurposeNewestFirst(EmailNormalizer.normalize(email), OtpPurpose.PASSWORD_RESET)
                .stream()
                .findFirst()
                .map(OtpVerification::getCreatedAt)
                .filter(createdAt -> createdAt.isAfter(threshold))
                .isPresent();
    }

    private void issueCode(User user) {
        String email = EmailNormalizer.normalize(user.getEmail());
        otpRepository.invalidateUnused(email, OtpPurpose.PASSWORD_RESET);

        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        String code = String.format("%06d", random.nextInt(1_000_000));
        otpRepository.save(OtpVerification.builder()
                .email(email)
                .otpCode(code)
                .expiryTime(now.plus(CODE_LIFETIME))
                .isUsed(false)
                .purpose(OtpPurpose.PASSWORD_RESET)
                .failedAttempts(0)
                .createdAt(now)
                .build());

        SendOtpEvent event = SendOtpEvent.builder()
                .email(user.getEmail())
                .otpCode(code)
                .name(user.getFirstName() != null ? user.getFirstName() : "Bạn")
                .purpose(OtpPurpose.PASSWORD_RESET.name())
                .build();
        try {
            rabbitTemplate.convertAndSend("auth.otp", event);
        } catch (Exception e) {
            log.error("Không gửi được sự kiện mã đặt lại mật khẩu qua RabbitMQ: {}", e.getMessage());
        }
    }

    private static boolean codesMatch(String expected, String actual) {
        if (actual == null) {
            return false;
        }
        return MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), actual.getBytes(StandardCharsets.UTF_8));
    }
}
