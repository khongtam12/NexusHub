package iuh.fit.workspaceservice.repository;

import iuh.fit.workspaceservice.model.Brand;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@ActiveProfiles("test")
class BrandRepositoryTest {

    @Autowired
    private BrandRepository brandRepository;

    @Autowired
    private TenantRepository tenantRepository;

    @Autowired
    private EntityManager entityManager;

    private Tenant tenant() {
        return tenantRepository.saveAndFlush(Tenant.builder()
                .name("Brand Tenant")
                .slug("brand-" + UUID.randomUUID())
                .status(TenantStatus.ACTIVE)
                .activeMode(TenantMode.RAG_MODE)
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024)
                .build());
    }

    private Brand brand(Tenant tenant, String name, boolean isDefault) {
        return brandRepository.saveAndFlush(Brand.builder().tenant(tenant).name(name).defaultBrand(isDefault).build());
    }

    @Test
    void sameNameIsRejectedInsideOneTenantOnly() {
        Tenant first = tenant();
        Tenant second = tenant();
        brand(first, "Acme", true);
        brand(second, "Acme", true);

        assertThatThrownBy(() -> brand(first, "Acme", false))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void listsDefaultFirstAndHidesArchived() {
        Tenant tenant = tenant();
        Brand zeta = brand(tenant, "Zeta", true);
        Brand alpha = brand(tenant, "Alpha", false);
        Brand archived = brand(tenant, "Old", false);
        archived.setArchivedAt(LocalDateTime.now());
        brandRepository.saveAndFlush(archived);

        assertThat(brandRepository.findByTenant_IdAndArchivedAtIsNullOrderByDefaultBrandDescNameAsc(tenant.getId()))
                .extracting(Brand::getId).containsExactly(zeta.getId(), alpha.getId());
        assertThat(brandRepository.findByTenant_IdOrderByDefaultBrandDescNameAsc(tenant.getId())).hasSize(3);
    }

    @Test
    void clearDefaultLeavesOtherTenantsUntouched() {
        Tenant tenant = tenant();
        Tenant other = tenant();
        Brand current = brand(tenant, "Current", true);
        Brand next = brand(tenant, "Next", false);
        Brand foreign = brand(other, "Foreign", true);

        brandRepository.clearDefaultExcept(tenant.getId(), next.getId());
        entityManager.clear();

        assertThat(brandRepository.findById(current.getId()).orElseThrow().isDefaultBrand()).isFalse();
        assertThat(brandRepository.findById(foreign.getId()).orElseThrow().isDefaultBrand()).isTrue();
    }

    @Test
    void findsOnlyTenantsWithoutBrand() {
        Tenant withBrand = tenant();
        Tenant withoutBrand = tenant();
        brand(withBrand, "Acme", true);

        assertThat(tenantRepository.findActiveTenantsWithoutBrand())
                .extracting(Tenant::getId)
                .contains(withoutBrand.getId())
                .doesNotContain(withBrand.getId());
    }

    @Test
    void deletingTenantDeletesItsBrands() {
        Tenant tenant = tenant();
        Brand brand = brand(tenant, "Acme", true);
        entityManager.clear();

        tenantRepository.deleteById(tenant.getId());
        tenantRepository.flush();
        entityManager.clear();

        assertThat(brandRepository.findById(brand.getId())).isEmpty();
    }
}
