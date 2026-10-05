package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.response.AdminTenantStatsResponse;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class AdminTenantStatsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 9, 26, 12, 0);

    @Autowired
    private AdminTenantService adminTenantService;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        tenantRepository.deleteAll();
    }

    @Test
    void emptySystemReturnsZerosForEveryStatus() {
        AdminTenantStatsResponse stats = adminTenantService.stats(NOW);

        assertThat(stats.total()).isZero();
        assertThat(stats.byStatus())
                .containsOnlyKeys("ACTIVE", "SUSPENDED", "TRIAL_EXPIRED", "DELETING", "DELETED")
                .allSatisfy((k, v) -> assertThat(v).isZero());
        assertThat(stats.createdLast7Days()).isZero();
        assertThat(stats.createdLast30Days()).isZero();
    }

    @Test
    void countsByStatus() {
        save("a", TenantStatus.ACTIVE, NOW.minusDays(1));
        save("b", TenantStatus.ACTIVE, NOW.minusDays(1));
        save("c", TenantStatus.SUSPENDED, NOW.minusDays(1));
        save("d", TenantStatus.DELETING, NOW.minusDays(1));

        AdminTenantStatsResponse stats = adminTenantService.stats(NOW);

        assertThat(stats.total()).isEqualTo(4);
        assertThat(stats.byStatus()).containsEntry("ACTIVE", 2L).containsEntry("SUSPENDED", 1L)
                .containsEntry("DELETING", 1L).containsEntry("DELETED", 0L);
    }

    @Test
    void recentWindowsRespectTheBoundaryAndExcludeUndatedRecords() {
        save("today", TenantStatus.ACTIVE, NOW.minusHours(2));
        save("six-days", TenantStatus.ACTIVE, NOW.minusDays(6));
        save("eight-days", TenantStatus.ACTIVE, NOW.minusDays(8));
        save("twenty-nine", TenantStatus.ACTIVE, NOW.minusDays(29));
        save("thirty-one", TenantStatus.ACTIVE, NOW.minusDays(31));
        save("exactly-7", TenantStatus.ACTIVE, NOW.minusDays(7));
        save("legacy", TenantStatus.ACTIVE, null);

        AdminTenantStatsResponse stats = adminTenantService.stats(NOW);

        assertThat(stats.createdLast7Days()).isEqualTo(2);
        assertThat(stats.createdLast30Days()).isEqualTo(5);
        assertThat(stats.total()).isEqualTo(7);
    }

    private void save(String name, TenantStatus status, LocalDateTime createdAt) {
        Tenant saved = tenantRepository.save(Tenant.builder()
                .name(name)
                .slug(name + "-" + UUID.randomUUID())
                .status(status)
                .activeMode(TenantMode.RAG_MODE)
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024)
                .build());
        // @PrePersist luôn đặt createdAt = hiện tại, nên chỉnh bằng SQL để dựng dữ liệu theo mốc.
        jdbcTemplate.update("update tenant set created_at = ? where id = ?", createdAt, saved.getId());
    }
}
