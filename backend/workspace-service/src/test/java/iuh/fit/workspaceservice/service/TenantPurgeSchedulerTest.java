package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Phase 5 â€” TenantPurgeScheduler chá»‰ Ä‘á»•i status, KHÃ”NG xoÃ¡ báº£n ghi, KHÃ”NG Ä‘á»™ng tá»›i tenant
 * chÆ°a quÃ¡ háº¡n hoáº·c khÃ´ng á»Ÿ tráº¡ng thÃ¡i DELETING.
 */
@DataJpaTest
@Import(TenantPurgeScheduler.class)
@ActiveProfiles("test")
class TenantPurgeSchedulerTest {

    @Autowired
    private TenantPurgeScheduler scheduler;
    @Autowired
    private TenantRepository tenantRepository;

    @Test
    void movesOnlyDeletingTenantsPastTheRestoreWindowToDeleted() {
        Tenant expired = save("Expired", TenantStatus.DELETING, LocalDateTime.now().minusDays(1));
        Tenant stillInWindow = save("Still In Window", TenantStatus.DELETING, LocalDateTime.now().plusDays(5));
        Tenant notDeleting = save("Active", TenantStatus.ACTIVE, null);

        scheduler.purgeExpiredDeletions();

        assertThat(tenantRepository.findById(expired.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.DELETED);
        assertThat(tenantRepository.findById(stillInWindow.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.DELETING);
        assertThat(tenantRepository.findById(notDeleting.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void neverDeletesTheRowItself() {
        Tenant expired = save("Expired", TenantStatus.DELETING, LocalDateTime.now().minusDays(1));

        scheduler.purgeExpiredDeletions();

        assertThat(tenantRepository.findById(expired.getId())).isPresent();
    }

    private Tenant save(String name, TenantStatus status, LocalDateTime deletedAt) {
        return tenantRepository.save(Tenant.builder()
                .name(name)
                .slug(name.toLowerCase().replace(" ", "-") + "-" + UUID.randomUUID())
                .status(status)
                .deletedAt(deletedAt)
                .activeMode(TenantMode.RAG_MODE)
                .build());
    }
}
