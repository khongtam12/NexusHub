package iuh.fit.identityservice.service;

import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.UserRefreshToken;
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
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.autoconfigure.orm.jpa.TestEntityManager;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Vai trò hệ thống chỉ đổi được trong nhóm vận hành. Tài khoản khách hàng không có đường
 * lên admin và tài khoản admin không bị hạ xuống khách hàng.
 */
@DataJpaTest
@Import({AdminUserService.class, AdminAuditService.class, BCryptPasswordEncoder.class})
@ActiveProfiles("test")
class AdminUserServiceTest {

    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private TestEntityManager entityManager;
    @MockBean
    private MembershipClient membershipClient;
    @MockBean
    private TokenRevocationService tokenRevocationService;
    @MockBean
    private PasswordResetService passwordResetService;

    private User superAdmin;
    private AdminActor actor;

    @BeforeEach
    void setUp() {
        superAdmin = save("super@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);
        actor = new AdminActor(superAdmin.getId(), superAdmin.getEmail(), SystemRole.SUPER_ADMIN);
    }

    @Test
    void promotesSupportAdminToSuperAdminAndWritesAudit() {
        User support = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);

        adminUserService.changeSystemRole(support.getId(), SystemRole.SUPER_ADMIN, "nhận bàn giao", actor);

        assertThat(userRepository.findById(support.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.CHANGE_SYSTEM_ROLE);
        assertThat(logs.get(0).getValueBefore()).isEqualTo("SUPPORT_ADMIN");
        assertThat(logs.get(0).getValueAfter()).isEqualTo("SUPER_ADMIN");
        assertThat(logs.get(0).getActorUserId()).isEqualTo(superAdmin.getId());
    }

    @Test
    void refusesToPromoteACustomerAccount() {
        User customer = save("customer@nexushub.test", SystemRole.USER, UserStatus.ACTIVE);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                customer.getId(), SystemRole.SUPPORT_ADMIN, "tiện tay", actor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_TARGET_NOT_ADMIN);

        assertThat(userRepository.findById(customer.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
        assertThat(auditLogRepository.findAll()).isEmpty();
    }

    @Test
    void refusesToDemoteAnAdminDownToCustomer() {
        User support = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                support.getId(), SystemRole.USER, "thu hồi quyền", actor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_ROLE_NOT_ADMIN);

        assertThat(userRepository.findById(support.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPPORT_ADMIN);
    }

    @Test
    void rejectsChangingOwnRole() {
        save("second-super@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                superAdmin.getId(), SystemRole.SUPPORT_ADMIN, "tự hạ cấp", actor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_CANNOT_CHANGE_OWN_ROLE);
    }

    @Test
    void rejectsDemotingTheLastActiveSuperAdmin() {
        User support = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);
        AdminActor supportActor =
                new AdminActor(support.getId(), support.getEmail(), SystemRole.SUPPORT_ADMIN);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                superAdmin.getId(), SystemRole.SUPPORT_ADMIN, "hạ cấp", supportActor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_LAST_SUPER_ADMIN);
    }

    @Test
    void aSuspendedSuperAdminDoesNotCountAsAFallback() {
        // Phép đếm phải chỉ tính SUPER_ADMIN đang hoạt động: một tài khoản đã bị khoá
        // không thể đăng nhập nên không cứu được hệ thống khỏi mất quyền vận hành.
        save("locked-super@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.SUSPENDED);
        User support = save("support@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);
        AdminActor supportActor =
                new AdminActor(support.getId(), support.getEmail(), SystemRole.SUPPORT_ADMIN);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                superAdmin.getId(), SystemRole.SUPPORT_ADMIN, "hạ cấp", supportActor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_LAST_SUPER_ADMIN);
    }

    @Test
    void allowsDemotingSuperAdminWhenAnotherActiveOneRemains() {
        User secondSuperAdmin = save("second-super@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);

        adminUserService.changeSystemRole(
                secondSuperAdmin.getId(), SystemRole.SUPPORT_ADMIN, "rời đội", actor);

        assertThat(userRepository.findById(secondSuperAdmin.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPPORT_ADMIN);
    }

    @Test
    void downgradeRevokesRefreshTokensButUpgradeDoesNot() {
        User demoted = save("demoted@nexushub.test", SystemRole.SUPER_ADMIN, UserStatus.ACTIVE);
        User promoted = save("promoted@nexushub.test", SystemRole.SUPPORT_ADMIN, UserStatus.ACTIVE);
        UserRefreshToken demotedToken = saveRefreshToken(demoted);
        UserRefreshToken promotedToken = saveRefreshToken(promoted);

        adminUserService.changeSystemRole(demoted.getId(), SystemRole.SUPPORT_ADMIN, "thu hồi", actor);
        adminUserService.changeSystemRole(promoted.getId(), SystemRole.SUPER_ADMIN, "cấp thêm", actor);

        // revokeAllByUserId là bulk update nên không đồng bộ vào persistence context;
        // phải đọc lại từ DB mới thấy kết quả thật.
        entityManager.flush();
        entityManager.clear();

        assertThat(refreshTokenRepository.findById(demotedToken.getId()).orElseThrow().getRevokedAt())
                .isNotNull();
        assertThat(refreshTokenRepository.findById(promotedToken.getId()).orElseThrow().getRevokedAt())
                .isNull();
    }

    @Test
    void rejectsUnknownUser() {
        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                "khong-ton-tai", SystemRole.SUPPORT_ADMIN, "test", actor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.USER_NOT_EXISTED);
    }

    private User save(String email, SystemRole role, UserStatus status) {
        return userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .systemRole(role)
                .status(status)
                .build());
    }

    private UserRefreshToken saveRefreshToken(User user) {
        return refreshTokenRepository.save(UserRefreshToken.builder()
                .user(user)
                .tenantId("tenant-1")
                .tokenHash("hash-" + UUID.randomUUID())
                .jti(UUID.randomUUID().toString())
                .expiresAt(LocalDateTime.now(ZoneOffset.UTC).plusDays(7))
                .build());
    }
}
