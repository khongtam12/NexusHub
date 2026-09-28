package iuh.fit.identityservice.service;

import iuh.fit.identityservice.model.User;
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
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@SpringBootTest
@ActiveProfiles("test")
class SessionRevocationOnAdminActionTest {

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

    @MockBean
    private TokenRevocationService tokenRevocationService;

    private AdminActor superAdmin;
    private User customer;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
        User admin = saveUser("admin@nexushub.test", SystemRole.SUPER_ADMIN);
        saveUser("second-admin@nexushub.test", SystemRole.SUPER_ADMIN);
        superAdmin = new AdminActor(admin.getId(), admin.getEmail(), SystemRole.SUPER_ADMIN);
        customer = saveUser("victim@nexushub.test", SystemRole.USER);
    }

    @Test
    void suspendingAUserRevokesLiveAccessTokens() {
        adminUserService.changeStatus(customer.getId(), UserStatus.SUSPENDED, "spam", superAdmin);

        verify(tokenRevocationService).revokeSessionsIssuedUntilNow(customer.getId());
    }

    @Test
    void reactivatingAUserDoesNotTouchTheMarker() {
        adminUserService.changeStatus(customer.getId(), UserStatus.SUSPENDED, "spam", superAdmin);
        org.mockito.Mockito.clearInvocations(tokenRevocationService);

        adminUserService.changeStatus(customer.getId(), UserStatus.ACTIVE, "khiếu nại hợp lệ", superAdmin);

        verify(tokenRevocationService, never()).revokeSessionsIssuedUntilNow(customer.getId());
    }

    @Test
    void forceLogoutRevokesLiveAccessTokens() {
        adminUserService.forceLogout(customer.getId(), "nghi ngờ lộ phiên", superAdmin);

        verify(tokenRevocationService).revokeSessionsIssuedUntilNow(customer.getId());
    }

    @Test
    void demotingASuperAdminRevokesTheirLiveAccessTokens() {
        User other = userRepository.findAll().stream()
                .filter(u -> u.getEmail().equals("second-admin@nexushub.test"))
                .findFirst().orElseThrow();

        adminUserService.changeSystemRole(other.getId(), SystemRole.SUPPORT_ADMIN, "giảm quyền", superAdmin);

        verify(tokenRevocationService).revokeSessionsIssuedUntilNow(other.getId());
    }

    @Test
    void promotingDoesNotRevokeSessions() {
        User support = saveUser("support@nexushub.test", SystemRole.SUPPORT_ADMIN);

        adminUserService.changeSystemRole(support.getId(), SystemRole.SUPER_ADMIN, "nâng quyền", superAdmin);

        verify(tokenRevocationService, never()).revokeSessionsIssuedUntilNow(support.getId());
    }

    private User saveUser(String email, SystemRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .password(passwordEncoder.encode("Password123!"))
                .status(UserStatus.ACTIVE)
                .systemRole(role)
                .build());
    }
}
