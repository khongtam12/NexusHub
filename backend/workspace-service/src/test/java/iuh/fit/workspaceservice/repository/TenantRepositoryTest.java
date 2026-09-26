package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
// Spring Boot 4.1 chuyển @DataJpaTest sang package mới (khác Boot 3.x
// org.springframework.boot.test.autoconfigure.orm.jpa mà identity-service dùng) — xác nhận
// bằng cách giải nén jar thật, không đoán.
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Xác nhận tầng JPA của workspace-service chạy được trên H2 — service này trước đây chỉ có
 * contextLoads rỗng.
 */
@DataJpaTest
@ActiveProfiles("test")
class TenantRepositoryTest {

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Tenant.TenantBuilder validTenant(String slug) {
        return Tenant.builder()
                .name("Phase 0 Tenant")
                .slug(slug)
                .status(TenantStatus.ACTIVE)
                .activeMode(TenantMode.RAG_MODE)
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024);
    }

    @Test
    void persistsTenantWithGeneratedId() {
        Tenant saved = tenantRepository.save(validTenant("phase0-" + UUID.randomUUID()).build());

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        // enableCompanies/showAttribution dùng @Builder.Default — xác nhận H2 áp default đúng
        // như Postgres, không lệch giữa hai chế độ.
        assertThat(saved.isEnableCompanies()).isTrue();
        assertThat(saved.isDeleted()).isFalse();
    }

    @Test
    void findsTenantByAppId() {
        String appId = "app" + System.nanoTime();
        tenantRepository.save(validTenant("phase0-appid-" + UUID.randomUUID())
                .appId(appId)
                .build());

        Optional<Tenant> found = tenantRepository.findByAppId(appId);

        assertThat(found).isPresent();
        assertThat(found.get().getAppId()).isEqualTo(appId);
    }

    @Test
    void findsTenantsByIdIn() {
        Tenant t1 = tenantRepository.save(validTenant("phase0-idin-1-" + UUID.randomUUID()).build());
        Tenant t2 = tenantRepository.save(validTenant("phase0-idin-2-" + UUID.randomUUID()).build());
        tenantRepository.save(validTenant("phase0-idin-3-" + UUID.randomUUID()).build());

        List<Tenant> found = tenantRepository.findByIdIn(List.of(t1.getId(), t2.getId()));

        assertThat(found).extracting(Tenant::getId)
                .containsExactlyInAnyOrder(t1.getId(), t2.getId());
    }

    /**
     * Xác nhận ghi/đọc được các giá trị enum P2 dùng lần đầu (SUSPENDED, WEBHOOK_MODE). Đây là
     * test JPA mapping bình thường — DB dev thật đã có sẵn CHECK constraint liệt kê đủ các giá
     * trị này từ trước (đã kiểm tra trực tiếp), nên không có rủi ro gì cần vá cho P2 hôm nay.
     */
    @Test
    void persistsAndReadsBackNewlyIntroducedEnumValues() {
        Tenant saved = tenantRepository.save(validTenant("phase1-enum-" + UUID.randomUUID())
                .status(TenantStatus.SUSPENDED)
                .activeMode(TenantMode.WEBHOOK_MODE)
                .build());

        Tenant reloaded = tenantRepository.findById(saved.getId()).orElseThrow();

        assertThat(reloaded.getStatus()).isEqualTo(TenantStatus.SUSPENDED);
        assertThat(reloaded.getActiveMode()).isEqualTo(TenantMode.WEBHOOK_MODE);
    }

    @Test
    void setsCreatedAtAndUpdatedAtOnPersist() {
        Tenant saved = tenantRepository.save(validTenant("phase1-createdat-" + UUID.randomUUID()).build());

        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getUpdatedAt()).isNotNull();
    }

    /**
     * Bản ghi tạo trước khi thêm cột createdAt phải đọc ra null, không lỗi (mục 4 của plan,
     * cùng cách User.createdAt đã xử lý ở P0). Chèn thẳng bằng SQL để bỏ qua @PrePersist —
     * mô phỏng đúng một hàng cũ thật sự không có giá trị, không phải một hàng mới bị null hoá.
     */
    @Test
    void readsLegacyRowWithNullCreatedAtWithoutError() {
        // id là varchar(36) đúng bằng độ dài một UUID chuẩn — không được thêm tiền tố.
        String id = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into tenant (id, name, slug, status, active_mode, max_agents, "
                        + "max_channels, max_kb_size_mb, enable_companies, prevent_company_updates, "
                        + "enable_test_workspace, show_attribution, disable_team_mentions, "
                        + "hide_csat_scores, deleted, show_teammate_presence, auto_away_enabled, "
                        + "auto_away_inactivity_minutes) values (?, ?, ?, ?, ?, ?, ?, ?, "
                        + "true, false, false, true, false, false, false, true, true, 15)",
                id, "Legacy Tenant", "legacy-slug-" + UUID.randomUUID(), "ACTIVE", "RAG_MODE", 5, 10, 1024);

        Tenant reloaded = tenantRepository.findById(id).orElseThrow();

        assertThat(reloaded.getCreatedAt()).isNull();
        assertThat(reloaded.getUpdatedAt()).isNull();
    }
}
