package iuh.fit.identityservice.service;

import iuh.fit.identityservice.dto.response.AdminUserStatsResponse;
import iuh.fit.identityservice.model.User;
import iuh.fit.identityservice.model.enums.SystemRole;
import iuh.fit.identityservice.model.enums.UserStatus;
import iuh.fit.identityservice.repository.AdminAuditLogRepository;
import iuh.fit.identityservice.repository.UserRefreshTokenRepository;
import iuh.fit.identityservice.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AdminUserStatsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 26, 12, 0);

    @Autowired
    private AdminUserService adminUserService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private UserRefreshTokenRepository refreshTokenRepository;
    @Autowired
    private AdminAuditLogRepository auditLogRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        refreshTokenRepository.deleteAll();
        auditLogRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    void emptySystemReturnsZerosForEveryKey() {
        AdminUserStatsResponse stats = adminUserService.stats(NOW);

        assertThat(stats.total()).isZero();
        assertThat(stats.byStatus()).containsOnlyKeys("ACTIVE", "SUSPENDED", "PENDING_VERIFICATION")
                .allSatisfy((k, v) -> assertThat(v).isZero());
        assertThat(stats.byRole()).containsOnlyKeys("USER", "SUPPORT_ADMIN", "SUPER_ADMIN");
        assertThat(stats.createdLast7Days()).isZero();
        assertThat(stats.createdLast30Days()).isZero();
    }

    @Test
    void countsByStatusAndRole() {
        save("a@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(1));
        save("b@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(1));
        save("c@t.test", UserStatus.SUSPENDED, SystemRole.USER, NOW.minusDays(1));
        save("d@t.test", UserStatus.PENDING_VERIFICATION, SystemRole.USER, NOW.minusDays(1));
        save("e@t.test", UserStatus.ACTIVE, SystemRole.SUPER_ADMIN, NOW.minusDays(1));
        save("f@t.test", UserStatus.ACTIVE, SystemRole.SUPPORT_ADMIN, NOW.minusDays(1));

        AdminUserStatsResponse stats = adminUserService.stats(NOW);

        assertThat(stats.total()).isEqualTo(6);
        assertThat(stats.byStatus()).containsEntry("ACTIVE", 4L)
                .containsEntry("SUSPENDED", 1L).containsEntry("PENDING_VERIFICATION", 1L);
        assertThat(stats.byRole()).containsEntry("USER", 4L)
                .containsEntry("SUPER_ADMIN", 1L).containsEntry("SUPPORT_ADMIN", 1L);
    }

    @Test
    void recentWindowsRespectTheBoundaryAndExcludeUndatedRecords() {
        save("today@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusHours(2));
        save("six-days@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(6));
        save("eight-days@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(8));
        save("twenty-nine@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(29));
        save("thirty-one@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(31));
        save("exactly-7@t.test", UserStatus.ACTIVE, SystemRole.USER, NOW.minusDays(7));
        save("legacy@t.test", UserStatus.ACTIVE, SystemRole.USER, null);

        AdminUserStatsResponse stats = adminUserService.stats(NOW);

        // Đúng 7 ngày tính là ngoài cửa sổ; tài khoản không có createdAt không nằm trong hai số
        // "gần đây" nhưng vẫn nằm trong total.
        assertThat(stats.createdLast7Days()).isEqualTo(2);
        assertThat(stats.createdLast30Days()).isEqualTo(5);
        assertThat(stats.total()).isEqualTo(7);
    }

    private void save(String email, UserStatus status, SystemRole role, LocalDateTime createdAt) {
        User saved = userRepository.save(User.builder()
                .email(email)
                .password("hashed")
                .status(status)
                .systemRole(role)
                .build());
        // @PrePersist luôn đặt createdAt = hiện tại và cột updatable=false, nên chỉnh bằng SQL.
        jdbcTemplate.update("update users set created_at = ? where id = ?", createdAt, saved.getId());
    }
}
