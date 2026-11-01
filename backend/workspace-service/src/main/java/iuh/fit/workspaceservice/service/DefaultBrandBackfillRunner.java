package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.repository.TenantRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultBrandBackfillRunner implements ApplicationRunner {
    private final TenantRepository tenantRepository;
    private final BrandService brandService;

    @Override
    public void run(ApplicationArguments args) {
        for (Tenant tenant : tenantRepository.findActiveTenantsWithoutBrand()) {
            try {
                brandService.createDefaultBrand(tenant);
            } catch (RuntimeException e) {
                log.warn("Could not create default brand for tenant {}: {}", tenant.getId(), e.getMessage());
            }
        }
    }
}
