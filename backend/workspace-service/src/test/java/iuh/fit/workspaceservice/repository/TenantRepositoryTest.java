package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
// Spring Boot 4.1 chuyá»ƒn @DataJpaTest sang package má»›i (khÃ¡c Boot 3.x
// org.springframework.boot.test.autoconfigure.orm.jpa mÃ  identity-service dÃ¹ng) â€” xÃ¡c nháº­n
// báº±ng cÃ¡ch giáº£i nÃ©n jar tháº­t, khÃ´ng Ä‘oÃ¡n.
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * XÃ¡c nháº­n táº§ng JPA cá»§a workspace-service cháº¡y Ä‘Æ°á»£c trÃªn H2 â€” service nÃ y trÆ°á»›c Ä‘Ã¢y chá»‰ cÃ³
 * contextLoads rá»—ng.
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
                .activeMode(TenantMode.RAG_MODE);
    }

    @Test
    void persistsTenantWithGeneratedId() {
        Tenant saved = tenantRepository.save(validTenant("phase0-" + UUID.randomUUID()).build());

        assertThat(saved.getId()).isNotBlank();
        assertThat(saved.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        // enableCompanies/showAttribution dÃ¹ng @Builder.Default â€” xÃ¡c nháº­n H2 Ã¡p default Ä‘Ãºng
        // nhÆ° Postgres, khÃ´ng lá»‡ch giá»¯a hai cháº¿ Ä‘á»™.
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
     * XÃ¡c nháº­n ghi/Ä‘á»c Ä‘Æ°á»£c cÃ¡c giÃ¡ trá»‹ enum P2 dÃ¹ng láº§n Ä‘áº§u (SUSPENDED, WEBHOOK_MODE). ÄÃ¢y lÃ 
     * test JPA mapping bÃ¬nh thÆ°á»ng â€” DB dev tháº­t Ä‘Ã£ cÃ³ sáºµn CHECK constraint liá»‡t kÃª Ä‘á»§ cÃ¡c giÃ¡
     * trá»‹ nÃ y tá»« trÆ°á»›c (Ä‘Ã£ kiá»ƒm tra trá»±c tiáº¿p), nÃªn khÃ´ng cÃ³ rá»§i ro gÃ¬ cáº§n vÃ¡ cho P2 hÃ´m nay.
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
     * Báº£n ghi táº¡o trÆ°á»›c khi thÃªm cá»™t createdAt pháº£i Ä‘á»c ra null, khÃ´ng lá»—i (má»¥c 4 cá»§a plan,
     * cÃ¹ng cÃ¡ch User.createdAt Ä‘Ã£ xá»­ lÃ½ á»Ÿ P0). ChÃ¨n tháº³ng báº±ng SQL Ä‘á»ƒ bá» qua @PrePersist â€”
     * mÃ´ phá»ng Ä‘Ãºng má»™t hÃ ng cÅ© tháº­t sá»± khÃ´ng cÃ³ giÃ¡ trá»‹, khÃ´ng pháº£i má»™t hÃ ng má»›i bá»‹ null hoÃ¡.
     */
    @Test
    void readsLegacyRowWithNullCreatedAtWithoutError() {
        // id lÃ  varchar(36) Ä‘Ãºng báº±ng Ä‘á»™ dÃ i má»™t UUID chuáº©n â€” khÃ´ng Ä‘Æ°á»£c thÃªm tiá»n tá»‘.
        String id = UUID.randomUUID().toString();
        jdbcTemplate.update(
                "insert into tenant (id, name, slug, status, active_mode, "
                        + "enable_companies, prevent_company_updates, "
                        + "enable_test_workspace, show_attribution, disable_team_mentions, "
                        + "hide_csat_scores, deleted, show_teammate_presence, auto_away_enabled, "
                        + "auto_away_inactivity_minutes) values (?, ?, ?, ?, ?, "
                        + "true, false, false, true, false, false, false, true, true, 15)",
                id, "Legacy Tenant", "legacy-slug-" + UUID.randomUUID(), "ACTIVE", "RAG_MODE");

        Tenant reloaded = tenantRepository.findById(id).orElseThrow();

        assertThat(reloaded.getCreatedAt()).isNull();
        assertThat(reloaded.getUpdatedAt()).isNull();
    }
}
