package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.event.SendOtpEvent;
import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.request.ResetPasswordRequest;
import iuh.fit.identityservice.dto.request.VerifyOtpRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.OtpVerification;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.OtpPurpose;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.OtpVerificationRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminTestTokens;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Luồng quên mật khẩu. Trọng tâm là những chỗ mà làm sai thì thành đường chiếm tài khoản: mã của
 * luồng này với luồng đăng ký không dùng lẫn được, giới hạn số lần thử có thật, tài khoản bị khoá
 * không tự gỡ khoá được, và phản hồi không để lộ email nào tồn tại.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PasswordResetTest {

    private static final String OLD_PASSWORD = "OldPassword123!";
    private static final String NEW_PASSWORD = "BrandNewPassword456!";
    private static final String EMAIL = "forgetful@nexushub.test";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private PasswordResetService passwordResetService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private OtpVerificationRepository otpRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    @MockBean
    private RabbitTemplate rabbitTemplate;
    @MockBean
    private TokenRevocationService tokenRevocationService;

    private User user;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        otpRepository.deleteAll();
        userRepository.deleteAll();
        user = saveUser(EMAIL, UserStatus.ACTIVE, SystemRole.USER);
    }

    // ---- Phát mã ----

    @Test
    void forgotPasswordSendsAPasswordResetCodeToTheUsersEmail() throws Exception {
        forgot(EMAIL).andExpect(status().isOk());

        SendOtpEvent event = lastEvent();
        assertThat(event.getEmail()).isEqualTo(EMAIL);
        assertThat(event.getPurpose()).isEqualTo("PASSWORD_RESET");
        assertThat(event.getOtpCode()).matches("\\d{6}");
    }

    @Test
    void responseIsIdenticalForExistingUnknownAndSuspendedEmails() throws Exception {
        saveUser("banned@nexushub.test", UserStatus.SUSPENDED, SystemRole.USER);

        String existing = body(forgot(EMAIL));
        String unknown = body(forgot("nobody@nexushub.test"));
        String suspended = body(forgot("banned@nexushub.test"));

        assertThat(unknown).isEqualTo(existing);
        assertThat(suspended).isEqualTo(existing);
        // Chỉ tài khoản thật và không bị khoá mới được phát mã.
        verify(rabbitTemplate, times(1)).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    @Test
    void secondRequestWithinTheCooldownDoesNotSendAnotherCode() throws Exception {
        forgot(EMAIL).andExpect(status().isOk());
        forgot(EMAIL).andExpect(status().isOk());

        verify(rabbitTemplate, times(1)).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    @Test
    void issuingANewCodeInvalidatesThePreviousOne() {
        passwordResetService.requestReset(EMAIL);
        String first = lastEvent().getOtpCode();
        backdateResetCodes();
        passwordResetService.requestReset(EMAIL);
        String second = lastEvent().getOtpCode();

        assertThat(otpRepository.findAll()).filteredOn(o -> !o.isUsed()).hasSize(1);
        if (!first.equals(second)) {
            assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, first, NEW_PASSWORD)));
        }
        assertThatCode(() -> passwordResetService.resetPassword(reset(EMAIL, second, NEW_PASSWORD)))
                .doesNotThrowAnyException();
    }

    // ---- Đặt lại ----

    @Test
    void resetChangesThePasswordAndEndsEverySession() throws Exception {
        AuthenticationResponse session = authenticationService.authenticate(login(OLD_PASSWORD));
        String code = requestCode();

        resetRequest(EMAIL, code, NEW_PASSWORD).andExpect(status().isOk());

        assertThatCode(() -> authenticationService.authenticate(login(NEW_PASSWORD))).doesNotThrowAnyException();
        assertThatThrownBy(() -> authenticationService.authenticate(login(OLD_PASSWORD)))
                .isInstanceOf(AppException.class);
        assertThatThrownBy(() -> authenticationService.refreshToken(session.getRefreshToken()))
                .isInstanceOf(AppException.class);
        verify(tokenRevocationService).revokeSessionsIssuedUntilNow(user.getId());
    }

    @Test
    void aCodeCanOnlyBeUsedOnce() {
        String code = requestCode();
        passwordResetService.resetPassword(reset(EMAIL, code, NEW_PASSWORD));

        assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, code, "AnotherPassword789!")));
    }

    @Test
    void fifthWrongAttemptBurnsTheCodeEvenIfTheRightCodeComesNext() {
        String code = requestCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < PasswordResetService.MAX_FAILED_ATTEMPTS; i++) {
            assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, wrong, NEW_PASSWORD)));
        }

        assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, code, NEW_PASSWORD)));
        assertThatCode(() -> authenticationService.authenticate(login(OLD_PASSWORD))).doesNotThrowAnyException();
    }

    @Test
    void wrongAttemptsBelowTheLimitStillAllowTheRightCode() {
        String code = requestCode();
        String wrong = code.equals("000000") ? "111111" : "000000";

        for (int i = 0; i < PasswordResetService.MAX_FAILED_ATTEMPTS - 1; i++) {
            assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, wrong, NEW_PASSWORD)));
        }

        assertThatCode(() -> passwordResetService.resetPassword(reset(EMAIL, code, NEW_PASSWORD)))
                .doesNotThrowAnyException();
    }

    @Test
    void expiredCodeIsRejected() {
        String code = requestCode();
        OtpVerification otp = otpRepository.findAll().get(0);
        otp.setExpiryTime(LocalDateTime.now(ZoneOffset.UTC).minusSeconds(1));
        otpRepository.save(otp);

        assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, code, NEW_PASSWORD)));
    }

    @Test
    void userSuspendedAfterTheCodeWasIssuedCannotUseIt() {
        String code = requestCode();
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        assertThatThrownBy(() -> passwordResetService.resetPassword(reset(EMAIL, code, NEW_PASSWORD)))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ACCOUNT_SUSPENDED);
        assertThat(userRepository.findById(user.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.SUSPENDED);
    }

    @Test
    void pendingUserIsActivatedByResettingThePassword() {
        User pending = saveUser("pending@nexushub.test", UserStatus.PENDING_VERIFICATION, SystemRole.USER);
        passwordResetService.requestReset("pending@nexushub.test");

        passwordResetService.resetPassword(reset("pending@nexushub.test", lastEvent().getOtpCode(), NEW_PASSWORD));

        assertThat(userRepository.findById(pending.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void errorsAreBadRequestNeverUnauthorized() throws Exception {
        // 401 sẽ kích hoạt cơ chế tự gia hạn phiên của frontend.
        requestCode();
        resetRequest(EMAIL, "999999".equals(lastEvent().getOtpCode()) ? "888888" : "999999", NEW_PASSWORD)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.INVALID_OTP.getCode()));
        resetRequest(EMAIL, lastEvent().getOtpCode(), "short")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.INVALID_PASSWORD.getCode()));
    }

    // ---- Tách bạch mục đích ----

    @Test
    void resetCodeCannotBeUsedToLogInThroughVerifyOtp() {
        String code = requestCode();

        VerifyOtpRequest verify = new VerifyOtpRequest();
        verify.setEmail(EMAIL);
        verify.setOtpCode(code);

        assertInvalidOtp(() -> authenticationService.verifyOtp(verify));
    }

    @Test
    void registrationCodeCannotBeUsedToResetThePassword() {
        saveOtp("123456", OtpPurpose.EMAIL_VERIFICATION);

        assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, "123456", NEW_PASSWORD)));
    }

    @Test
    void legacyCodeWithoutAPurposeIsAcceptedByNeitherFlow() {
        saveOtp("123456", null);

        VerifyOtpRequest verify = new VerifyOtpRequest();
        verify.setEmail(EMAIL);
        verify.setOtpCode("123456");

        assertInvalidOtp(() -> authenticationService.verifyOtp(verify));
        assertInvalidOtp(() -> passwordResetService.resetPassword(reset(EMAIL, "123456", NEW_PASSWORD)));
    }

    // ---- Admin gửi mã thay user ----

    @Test
    void supportAdminCanSendAResetCodeAndItIsAudited() throws Exception {
        User support = saveUser("support@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPPORT_ADMIN);

        adminSend(support, user.getId(), "khách gọi hotline báo quên mật khẩu").andExpect(status().isOk());

        assertThat(lastEvent().getPurpose()).isEqualTo("PASSWORD_RESET");
        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.SEND_PASSWORD_RESET);
        assertThat(logs.get(0).getTargetId()).isEqualTo(user.getId());
        assertThat(logs.get(0).getActorUserId()).isEqualTo(support.getId());
        assertThat(logs.get(0).getReason()).isEqualTo("khách gọi hotline báo quên mật khẩu");
    }

    @Test
    void adminSendIgnoresTheCooldown() throws Exception {
        User admin = saveUser("super@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN);
        passwordResetService.requestReset(EMAIL);

        adminSend(admin, user.getId(), "gửi lại theo yêu cầu").andExpect(status().isOk());

        verify(rabbitTemplate, times(2)).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    @Test
    void adminSendIsRefusedForASuspendedUser() throws Exception {
        User admin = saveUser("super@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN);
        user.setStatus(UserStatus.SUSPENDED);
        userRepository.save(user);

        adminSend(admin, user.getId(), "thử")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PASSWORD_RESET_TARGET_SUSPENDED.getCode()));
        verify(rabbitTemplate, never()).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    @Test
    void adminSendIsRefusedForAnotherAdminAccount() throws Exception {
        User admin = saveUser("super@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN);
        User otherAdmin = saveUser("other@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPPORT_ADMIN);

        adminSend(admin, otherAdmin.getId(), "thử")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(ErrorCode.PASSWORD_RESET_TARGET_ADMIN.getCode()));
        verify(rabbitTemplate, never()).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    @Test
    void adminSendRequiresAReasonAndAnAdmin() throws Exception {
        User admin = saveUser("super@nexushub.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN);
        User plain = saveUser("plain@nexushub.test", UserStatus.ACTIVE, SystemRole.USER);

        adminSend(admin, user.getId(), "").andExpect(status().isBadRequest());
        adminSend(plain, user.getId(), "thử").andExpect(status().isForbidden());
        mockMvc.perform(post(adminEndpoint(user.getId()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"thử\"}"))
                .andExpect(status().isUnauthorized());
        verify(rabbitTemplate, never()).convertAndSend(eq("auth.otp"), any(SendOtpEvent.class));
    }

    // ---- Tiện ích ----

    private String requestCode() {
        passwordResetService.requestReset(EMAIL);
        return lastEvent().getOtpCode();
    }

    private SendOtpEvent lastEvent() {
        ArgumentCaptor<SendOtpEvent> captor = ArgumentCaptor.forClass(SendOtpEvent.class);
        verify(rabbitTemplate, atLeastOnce()).convertAndSend(eq("auth.otp"), captor.capture());
        List<SendOtpEvent> events = captor.getAllValues();
        return events.get(events.size() - 1);
    }

    /** Lùi mốc phát của mọi mã để lần xin mã kế tiếp không bị thời gian chờ chặn. */
    private void backdateResetCodes() {
        otpRepository.findAll().forEach(o -> {
            o.setCreatedAt(o.getCreatedAt().minus(PasswordResetService.RESEND_COOLDOWN).minusSeconds(1));
            otpRepository.save(o);
        });
    }

    private void saveOtp(String code, OtpPurpose purpose) {
        otpRepository.save(OtpVerification.builder()
                .email(EMAIL)
                .otpCode(code)
                .expiryTime(LocalDateTime.now(ZoneOffset.UTC).plusMinutes(5))
                .purpose(purpose)
                .build());
    }

    private void assertInvalidOtp(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.INVALID_OTP);
    }

    private ResultActions forgot(String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/forgot-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\"}"));
    }

    private ResultActions resetRequest(String email, String code, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/reset-password")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"email\":\"" + email + "\",\"otpCode\":\"" + code
                        + "\",\"newPassword\":\"" + password + "\"}"));
    }

    private ResultActions adminSend(User actor, String targetId, String reason) throws Exception {
        return mockMvc.perform(post(adminEndpoint(targetId))
                .header("Authorization", AdminTestTokens.bearer(actor.getId(), actor.getSystemRole().name()))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"reason\":\"" + reason + "\"}"));
    }

    private static String adminEndpoint(String userId) {
        return "/api/v1/admin/users/" + userId + "/send-password-reset";
    }

    private String body(ResultActions actions) throws Exception {
        MvcResult result = actions.andExpect(status().isOk()).andReturn();
        return result.getResponse().getContentAsString();
    }

    private ResetPasswordRequest reset(String email, String code, String password) {
        ResetPasswordRequest request = new ResetPasswordRequest();
        request.setEmail(email);
        request.setOtpCode(code);
        request.setNewPassword(password);
        return request;
    }

    private AuthenticationRequest login(String password) {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail(EMAIL);
        request.setPassword(password);
        return request;
    }

    private User saveUser(String email, UserStatus status, SystemRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(OLD_PASSWORD))
                .status(status)
                .systemRole(role)
                .build());
    }
}
