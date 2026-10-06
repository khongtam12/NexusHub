package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.request.RegisterRequest;
import iuh.fit.identityservice.dto.request.VerifyOtpRequest;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.IncorrectResultSizeDataAccessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Hai email chỉ khác kiểu chữ là cùng một tài khoản (theo cách các nhà cung cấp email xử lý).
 * Đăng nhập là luồng lõi nên có hẳn các ca tài khoản cũ còn lưu chữ hoa.
 */
@SpringBootTest
@ActiveProfiles("test")
class EmailCaseInsensitivityTest {

    private static final String PASSWORD = "Password123!";

    @Autowired
    private UserRepository userRepository;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private OtpVerificationRepository otpRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private final AdminActor superAdmin = new AdminActor("actor-id", "actor@nexushub.test", SystemRole.SUPER_ADMIN);

    @AfterEach
    void cleanUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        otpRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void lookupIgnoresCase() {
        save("bob@nexushub.test", UserStatus.ACTIVE);

        assertThat(userRepository.findUserByEmail("bob@nexushub.test")).isPresent();
        assertThat(userRepository.findUserByEmail("BOB@NEXUSHUB.TEST")).isPresent();
        assertThat(userRepository.findUserByEmail("  Bob@Nexushub.Test  ")).isPresent();
        assertThat(userRepository.findUserByEmail("someone-else@nexushub.test")).isEmpty();
        assertThat(userRepository.findUserByEmail(null)).isEmpty();
    }

    @Test
    void legacyAccountStoredWithUppercaseCanStillLogInWithAnyCasing() {
        // Bỏ qua chuẩn hoá lúc ghi để dựng đúng dữ liệu cũ: đây là ca bảo vệ người dùng hiện có.
        save("Legacy.User@Nexushub.Test", UserStatus.ACTIVE);

        for (String typed : new String[] {"Legacy.User@Nexushub.Test", "legacy.user@nexushub.test", "LEGACY.USER@NEXUSHUB.TEST"}) {
            assertThatCode(() -> authenticationService.authenticate(login(typed))).doesNotThrowAnyException();
        }
    }

    @Test
    void wrongPasswordStillFailsRegardlessOfCase() {
        save("bob@nexushub.test", UserStatus.ACTIVE);
        AuthenticationRequest wrong = login("BOB@nexushub.test");
        wrong.setPassword("not-the-password");

        assertThatThrownBy(() -> authenticationService.authenticate(wrong))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void registrationIsRejectedWhenTheEmailDiffersOnlyByCase() {
        User existing = save("bob@nexushub.test", UserStatus.ACTIVE);

        RegisterRequest request = new RegisterRequest();
        request.setEmail("Bob@Nexushub.Test");
        request.setPassword(PASSWORD);
        request.setFirstName("B");
        request.setLastName("B");

        assertThatThrownBy(() -> authenticationService.register(request))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_EMAIL_EXISTED);

        assertThat(userRepository.count()).isEqualTo(1);
        assertThat(userRepository.findById(existing.getId())).isPresent();
    }

    @Test
    void adminCreationIsRejectedWhenTheEmailDiffersOnlyByCaseFromACustomer() {
        save("customer@nexushub.test", UserStatus.ACTIVE);

        assertThatThrownBy(() -> adminUserService.createAdminAccount(
                "Customer@Nexushub.Test", PASSWORD, "Op", "Erator", SystemRole.SUPPORT_ADMIN, "test", superAdmin))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_EMAIL_EXISTED);

        assertThat(userRepository.count()).isEqualTo(1);
    }

    @Test
    void adminCreatedWithMixedCaseIsStoredNormalizedAndLogsInWithAnyCasing() {
        adminUserService.createAdminAccount(
                "Ops.Probe@Nexushub.Test", PASSWORD, "Op", "Erator", SystemRole.SUPPORT_ADMIN, "test", superAdmin);

        assertThat(userRepository.findAll()).extracting(User::getEmail).containsExactly("ops.probe@nexushub.test");
        for (String typed : new String[] {"Ops.Probe@Nexushub.Test", "ops.probe@nexushub.test"}) {
            assertThatCode(() -> authenticationService.authenticate(login(typed))).doesNotThrowAnyException();
        }
    }

    @Test
    void otpVerificationWorksWithADifferentCaseThanTheStoredOtp() {
        save("newbie@nexushub.test", UserStatus.PENDING_VERIFICATION);
        // OTP của tài khoản cũ có thể đã lưu theo kiểu chữ khác với kiểu chữ người dùng gõ lúc xác thực.
        otpRepository.save(OtpVerification.builder()
                .email("Newbie@Nexushub.Test")
                .otpCode("123456")
                .expiryTime(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5))
                .purpose(OtpPurpose.EMAIL_VERIFICATION)
                .build());

        VerifyOtpRequest verify = new VerifyOtpRequest();
        verify.setEmail("NEWBIE@nexushub.test");
        verify.setOtpCode("123456");

        assertThat(authenticationService.verifyOtp(verify).isAuthenticated()).isTrue();
        assertThat(userRepository.findUserByEmail("newbie@nexushub.test").orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void twoLegacyRowsDifferingOnlyByCaseFailLoudlyInsteadOfPickingOne() {
        save("dup@nexushub.test", UserStatus.ACTIVE);
        save("Dup@Nexushub.Test", UserStatus.ACTIVE);

        assertThatThrownBy(() -> userRepository.findUserByEmail("dup@nexushub.test"))
                .isInstanceOf(IncorrectResultSizeDataAccessException.class);
    }

    private User save(String email, UserStatus status) {
        return userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .status(status)
                .systemRole(SystemRole.USER)
                .build());
    }

    private AuthenticationRequest login(String email) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail(email);
        request.setPassword(PASSWORD);
        return request;
    }
}
