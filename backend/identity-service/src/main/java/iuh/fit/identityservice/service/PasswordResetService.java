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

    @Transactional
    public void requestReset(String email) {
        Optional<User> found = userRepository.findUserByEmail(email);
        if (found.isEmpty()) {
            return;
        }
        User user = found.get();
        if (user.getStatus() == UserStatus.SUSPENDED) {
            return;
        }
        if (issuedWithinCooldown(user.getEmail())) {
            return;
        }
        issueCode(user);
    }

    @Transactional
    public void issueForAdmin(User user) {
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.PASSWORD_RESET_TARGET_SUSPENDED);
        }
        issueCode(user);
    }

    @Transactional(noRollbackFor = AppException.class)
    public void resetPassword(ResetPasswordRequest request) {
        String email = EmailNormalizer.normalize(request.getEmail());
        if (email == null) {
            throw new AppException(ErrorCode.INVALID_OTP);
        }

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
        if (user.getStatus() == UserStatus.SUSPENDED) {
            throw new AppException(ErrorCode.ACCOUNT_SUSPENDED);
        }

        otp.setUsed(true);
        otpRepository.save(otp);

        user.setPassword(passwordEncoder.encode(request.getNewPassword()));
        if (user.getStatus() == UserStatus.PENDING_VERIFICATION) {
            user.setStatus(UserStatus.ACTIVE);
        }
        userRepository.save(user);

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
