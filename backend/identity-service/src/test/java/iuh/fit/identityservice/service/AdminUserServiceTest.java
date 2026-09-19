package iuh.fit.identityservice.service;

import iuh.fit.identityservice.client.MembershipClient;
import iuh.fit.identityservice.exception.AppException;
import iuh.fit.identityservice.exception.ErrorCode;
import iuh.fit.identityservice.model.AdminAuditLog;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.UserRefreshToken;
import iuh.fit.identityservice.model.enums.AdminAuditAction;
import iuh.fit.identityservice.model.enums.SystemRole;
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
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import({AdminUserService.class, AdminAuditService.class})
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

    private User superAdmin;
    private AdminActor actor;

    @BeforeEach
    void setUp() {
        superAdmin = save("super@nexushub.test", SystemRole.SUPER_ADMIN);
        actor = new AdminActor(superAdmin.getId(), superAdmin.getEmail(), SystemRole.SUPER_ADMIN);
    }

    @Test
    void promotesUserAndWritesAudit() {
        User target = save("member@nexushub.test", SystemRole.USER);

        adminUserService.changeSystemRole(target.getId(), SystemRole.SUPPORT_ADMIN, "vào ca trực", actor);

        assertThat(userRepository.findById(target.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPPORT_ADMIN);

        List<AdminAuditLog> logs = auditLogRepository.findAll();
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0).getAction()).isEqualTo(AdminAuditAction.CHANGE_SYSTEM_ROLE);
        assertThat(logs.get(0).getValueBefore()).isEqualTo("USER");
        assertThat(logs.get(0).getValueAfter()).isEqualTo("SUPPORT_ADMIN");
        assertThat(logs.get(0).getReason()).isEqualTo("vào ca trực");
        assertThat(logs.get(0).getActorUserId()).isEqualTo(superAdmin.getId());
    }

    @Test
    void rejectsChangingOwnRole() {
        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                superAdmin.getId(), SystemRole.USER, "tự hạ cấp", actor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_CANNOT_CHANGE_OWN_ROLE);
    }

    @Test
    void rejectsDemotingTheLastSuperAdmin() {
        User secondAdminActor = save("other@nexushub.test", SystemRole.SUPPORT_ADMIN);
        AdminActor supportActor = new AdminActor(
                secondAdminActor.getId(), secondAdminActor.getEmail(), SystemRole.SUPPORT_ADMIN);

        assertThatThrownBy(() -> adminUserService.changeSystemRole(
                superAdmin.getId(), SystemRole.USER, "hạ cấp", supportActor))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(ErrorCode.ADMIN_LAST_SUPER_ADMIN);

        assertThat(userRepository.findById(superAdmin.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.SUPER_ADMIN);
    }

    @Test
    void allowsDemotingSuperAdminWhenAnotherOneRemains() {
        User secondSuperAdmin = save("second-super@nexushub.test", SystemRole.SUPER_ADMIN);

        adminUserService.changeSystemRole(secondSuperAdmin.getId(), SystemRole.USER, "rời đội", actor);

        assertThat(userRepository.findById(secondSuperAdmin.getId()).orElseThrow().getSystemRole())
                .isEqualTo(SystemRole.USER);
    }

    @Test
    void downgradeRevokesRefreshTokensButUpgradeDoesNot() {
        User demoted = save("demoted@nexushub.test", SystemRole.SUPPORT_ADMIN);
        User promoted = save("promoted@nexushub.test", SystemRole.USER);
        UserRefreshToken demotedToken = saveRefreshToken(demoted);
        UserRefreshToken promotedToken = saveRefreshToken(promoted);

        adminUserService.changeSystemRole(demoted.getId(), SystemRole.USER, "thu hồi quyền", actor);
        adminUserService.changeSystemRole(promoted.getId(), SystemRole.SUPPORT_ADMIN, "cấp quyền", actor);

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

    private User save(String email, SystemRole role) {
        return userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .systemRole(role)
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
