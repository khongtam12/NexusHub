package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.request.AuthenticationRequest;
import iuh.fit.identityservice.dto.response.AuthenticationResponse;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import iuh.fit.identityservice.security.AdminActor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class ForceLogoutTest {

    private static final String PASSWORD = "Password123!";

    @Autowired
    private AuthenticationService authenticationService;
    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private PasswordEncoder passwordEncoder;

    private AdminActor support;
    private User target;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        User supportUser = saveUser("support@nexushub.test", SystemRole.SUPPORT_ADMIN);
        support = new AdminActor(supportUser.getId(), supportUser.getEmail(), SystemRole.SUPPORT_ADMIN);
        target = saveUser("victim@nexushub.test", SystemRole.USER);
    }

    @Test
    void revokesRefreshTokensSoRenewalFails() throws Exception {
        AuthenticationResponse session = authenticationService.authenticate(login());

        adminUserService.forceLogout(target.getId(), "nghi ngờ lộ phiên", support);

        assertThatThrownBy(() -> authenticationService.refreshToken(session.getRefreshToken()))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.UNAUTHENTICATED);
    }

    @Test
    void doesNotBlockLoggingInAgain() {
        authenticationService.authenticate(login());
        adminUserService.forceLogout(target.getId(), "nghi ngờ lộ phiên", support);

        // Khác với khoá tài khoản: buộc đăng xuất chỉ cắt phiên hiện tại.
        assertThatCode(() -> authenticationService.authenticate(login())).doesNotThrowAnyException();
        assertThat(userRepository.findById(target.getId()).orElseThrow().getStatus())
                .isEqualTo(UserStatus.ACTIVE);
    }

    @Test
    void writesAudit() {
        adminUserService.forceLogout(target.getId(), "nghi ngờ lộ phiên", support);

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.FORCE_LOGOUT);
        assertThat(logs.get(0).getActorRole()).isEqualTo(SystemRole.SUPPORT_ADMIN);
        assertThat(logs.get(0).getReason()).isEqualTo("nghi ngờ lộ phiên");
    }

    @Test
    void rejectsUnknownUser() {
        assertThatThrownBy(() -> adminUserService.forceLogout("khong-ton-tai", "test", support))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_EXISTED);
    }

    @Test
    void ordinaryLogoutStillWorks() throws Exception {
        AuthenticationResponse session = authenticationService.authenticate(login());

        assertThatCode(() -> authenticationService.logout(session.getRefreshToken()))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> authenticationService.refreshToken(session.getRefreshToken()))
                .isInstanceOf(AppException.class);
    }

    private User saveUser(String email, SystemRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode(PASSWORD))
                .systemRole(role)
                .build());
    }

    private AuthenticationRequest login() {
        AuthenticationRequest request = new AuthenticationRequest();
        request.setEmail("victim@nexushub.test");
        request.setPassword(PASSWORD);
        return request;
    }
}
