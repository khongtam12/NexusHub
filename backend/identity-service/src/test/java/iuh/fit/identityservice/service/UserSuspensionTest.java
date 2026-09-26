package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.request.ResendOtpRequest;
import iuh.fit.identityservice.dto.request.VerifyOtpRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phủ toàn bộ đường thoát của một tài khoản bị khoá: đăng nhập, gia hạn token,
 * và tự mở khoá bằng OTP.
 */
@SpringBootTest
@ActiveProfiles("test")
class UserSuspensionTest {

    private static final String PASSWORD = "Password123!";

    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private OtpVerificationRepository otpRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private AdminActor admin;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        otpRepository.deleteAll();
        userRepository.deleteAll();
        User adminUser = saveUser("admin@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN);
        admin = new AdminActor(adminUser.getId(), adminUser.getEmail(), SystemRole.SUPER_ADMIN);
    }

    @Test
    void suspendedUserWithTheRightPasswordIsToldTheAccountIsSuspended() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);

        assertThatThrownBy(() -> authenticationService.authenticate(login("victim@nexushub.test")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
    }

    @Test
    void suspensionIsNotRevealedToSomeoneWhoDoesNotKnowThePassword() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);

        AuthenticationRequest wrongPassword = login("victim@nexushub.test");
        wrongPassword.setPassword("SomethingElse999!");

        assertThatThrownBy(() -> authenticationService.authenticate(wrongPassword))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void suspensionRevokesExistingRefreshTokensAndBlocksRenewal() throws Exception {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        AuthenticationResponse session = authenticationService.authenticate(login("victim@nexushub.test"));
        String refreshToken = session.getRefreshToken();

        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);

        assertThatThrownBy(() -> authenticationService.refreshToken(refreshToken))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
    }

    @Test
    void suspendedUserCannotRenewWithAnUnrevokedRefreshToken() throws Exception {
        // Kiểm tra riêng chốt chặn trong luồng refresh: khoá tài khoản thẳng trong DB để
        // refresh token KHÔNG bị thu hồi, chứng minh chốt chặn không phụ thuộc việc revoke.
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        AuthenticationResponse session = authenticationService.authenticate(login("victim@nexushub.test"));

        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        assertThatThrownBy(() -> authenticationService.refreshToken(session.getRefreshToken()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
    }

    @Test
    void suspendedUserCannotRequestANewOtp() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);

        ResendOtpRequest request = new ResendOtpRequest();
        request.setEmail("victim@nexushub.test");

        assertThatThrownBy(() -> authenticationService.resendOtp(request))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void suspendedUserCannotLiftTheBanByVerifyingAnOtp() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);
        saveOtp("victim@nexushub.test", "123456");

        assertThatThrownBy(() -> authenticationService.verifyOtp(verify("victim@nexushub.test", "123456")))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);

        assertThat(userRepository.findById(user.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.SUSPENDED);
    }

    @Test
    void reactivatedUserCanLogInAgain() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);
        adminUserService.changeStatus(user.getId(), UserStatus.SUSPENDED, "spam", admin);
        adminUserService.changeStatus(user.getId(), UserStatus.ACTIVE, "khiếu nại hợp lệ", admin);

        assertThatCode(() -> authenticationService.authenticate(login("victim@nexushub.test")))
                .doesNotThrowAnyException();
    }

    @Test
    void adminCannotSuspendThemselves() {
        assertThatThrownBy(() -> adminUserService.changeStatus(
                admin.userId(), UserStatus.SUSPENDED, "tự khoá", admin))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_CANNOT_CHANGE_OWN_STATUS);
    }

    @Test
    void adminCannotSetPendingVerificationStatus() {
        User user = saveUser("victim@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);

        assertThatThrownBy(() -> adminUserService.changeStatus(
                user.getId(), UserStatus.PENDING_VERIFICATION, "thử", admin))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_UNSUPPORTED_STATUS);
    }

    @Test
    void pendingUserStillActivatesThroughOtpAsBefore() {
        // Hồi quy: luồng kích hoạt tài khoản mới không được vỡ vì bản vá tự gỡ khoá.
        User user = saveUser("newbie@nexushub.test", UserStatus.PENDING_VERIFICATION, SystemRole.USER);
        saveOtp("newbie@nexushub.test", "654321");

        AuthenticationResponse response =
                authenticationService.verifyOtp(verify("newbie@nexushub.test", "654321"));

        assertThat(response.isAuthenticated()).isTrue();
        assertThat(userRepository.findById(user.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void pendingUserCanStillRequestAnotherOtp() {
        saveUser("newbie@nexushub.test", UserStatus.PENDING_VERIFICATION, SystemRole.USER);
        ResendOtpRequest request = new ResendOtpRequest();
        request.setEmail("newbie@nexushub.test");

        assertThatCode(() -> authenticationService.resendOtp(request)).doesNotThrowAnyException();
    }

    private User saveUser(String email, UserStatus status, SystemRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .status(status)
                .systemRole(role)
                .build());
    }

    private void saveOtp(String email, String code) {
        otpRepository.save(OtpVerification.builder()
                .email(email)
                .otpCode(code)
                .expiryTime(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5))
                .purpose(OtpPurpose.EMAIL_VERIFICATION)
                .build());
    }

    private AuthenticationRequest login(String email) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail(email);
        request.setPassword(PASSWORD);
        return request;
    }

    private VerifyOtpRequest verify(String email, String code) {
        VerifyOtpRequest request = new VerifyOtpRequest();
        request.setEmail(email);
        request.setOtpCode(code);
        return request;
    }
}
