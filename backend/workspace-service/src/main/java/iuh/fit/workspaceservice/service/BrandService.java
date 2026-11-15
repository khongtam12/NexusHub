package iuh.fit.workspaceservice.service;

import feign.FeignException;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.dto.request.BrandRequest;
import iuh.fit.workspaceservice.dto.response.BrandResponse;
import iuh.fit.workspaceservice.model.Brand;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.service.billing.PlanEntitlementGuard;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Slf4j
@Service
@RequiredArgsConstructor
public class BrandService {
    private static final int MAX_NAME_LENGTH = 120;
    private static final int MAX_LOGO_URL_LENGTH = 500;
    private static final Set<String> EDITOR_ROLES = Set.of("OWNER", "ADMIN");

    private final BrandRepository brandRepository;
    private final TenantRepository tenantRepository;
    private final MembershipClient membershipClient;
    private final ObjectProvider<PlanEntitlementGuard> planEntitlementGuardProvider;

    @Transactional(readOnly = true)
    public List<BrandResponse> listBrands(String tenantId, boolean includeArchived) {
        List<Brand> brands = includeArchived
                ? brandRepository.findByTenant_IdOrderByDefaultBrandDescNameAsc(tenantId)
                : brandRepository.findByTenant_IdAndArchivedAtIsNullOrderByDefaultBrandDescNameAsc(tenantId);
        return brands.stream().map(BrandResponse::from).toList();
    }

    @Transactional
    public BrandResponse createBrand(String tenantId, String userId, BrandRequest request) {
        requireEditor(tenantId, userId);
        String name = normalizeName(request);
        if (brandRepository.existsByTenant_IdAndNameIgnoreCase(tenantId, name)) {
            throw duplicateName();
        }
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Workspace not found"));
        requireBrandCapacity(tenantId);
        Brand brand = Brand.builder()
                .tenant(tenant)
                .name(name)
                .logoUrl(normalizeLogoUrl(request))
                .build();
        return BrandResponse.from(brandRepository.saveAndFlush(brand));
    }

    @Transactional
    public BrandResponse updateBrand(String tenantId, String userId, String brandId, BrandRequest request) {
        requireEditor(tenantId, userId);
        Brand brand = requireBrand(tenantId, brandId);
        String name = normalizeName(request);
        if (brandRepository.existsByTenant_IdAndNameIgnoreCaseAndIdNot(tenantId, name, brandId)) {
            throw duplicateName();
        }
        brand.setName(name);
        brand.setLogoUrl(normalizeLogoUrl(request));
        return BrandResponse.from(brandRepository.saveAndFlush(brand));
    }

    @Transactional
    public BrandResponse setDefaultBrand(String tenantId, String userId, String brandId) {
        requireEditor(tenantId, userId);
        Brand brand = requireBrand(tenantId, brandId);
        if (brand.getArchivedAt() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An archived brand cannot be the default");
        }
        brandRepository.clearDefaultExcept(tenantId, brandId);
        brand.setDefaultBrand(true);
        return BrandResponse.from(brandRepository.saveAndFlush(brand));
    }

    @Transactional
    public BrandResponse archiveBrand(String tenantId, String userId, String brandId) {
        requireEditor(tenantId, userId);
        Brand brand = requireBrand(tenantId, brandId);
        if (brand.isDefaultBrand()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The default brand cannot be archived");
        }
        if (brand.getArchivedAt() == null) {
            brand.setArchivedAt(LocalDateTime.now(ZoneOffset.UTC));
        }
        return BrandResponse.from(brandRepository.saveAndFlush(brand));
    }

    @Transactional
    public BrandResponse unarchiveBrand(String tenantId, String userId, String brandId) {
        requireEditor(tenantId, userId);
        Brand brand = requireBrand(tenantId, brandId);
        if (brand.getArchivedAt() != null) {
            requireBrandCapacity(tenantId);
            brand.setArchivedAt(null);
        }
        return BrandResponse.from(brandRepository.saveAndFlush(brand));
    }

    @Transactional
    public void createDefaultBrand(Tenant tenant) {
        String customerFacingName = tenant.getCustomerFacingName();
        String name = customerFacingName != null && !customerFacingName.isBlank()
                ? customerFacingName.trim()
                : tenant.getName().trim();
        brandRepository.save(Brand.builder()
                .tenant(tenant)
                .name(name.length() > MAX_NAME_LENGTH ? name.substring(0, MAX_NAME_LENGTH) : name)
                .defaultBrand(true)
                .build());
    }

    private Brand requireBrand(String tenantId, String brandId) {
        return brandRepository.findByIdAndTenant_Id(brandId, tenantId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Brand not found"));
    }

    private void requireEditor(String tenantId, String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Owner or Admin role is required");
        }
        String role = null;
        try {
            MemberRoleResponse member = membershipClient.getMemberRole(tenantId, userId);
            role = member != null ? member.role() : null;
        } catch (FeignException e) {
            log.warn("Could not resolve role of user {} in tenant {}: {}", userId, tenantId, e.getMessage());
        }
        if (role == null || !EDITOR_ROLES.contains(role.trim().toUpperCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Owner or Admin role is required");
        }
    }

    private String normalizeName(BrandRequest request) {
        String name = request.name() != null ? request.name().trim() : "";
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Brand name must be 1-120 characters");
        }
        return name;
    }

    private String normalizeLogoUrl(BrandRequest request) {
        String logoUrl = request.logoUrl() != null ? request.logoUrl().trim() : "";
        if (logoUrl.length() > MAX_LOGO_URL_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Logo URL is too long");
        }
        return logoUrl.isEmpty() ? null : logoUrl;
    }

    private ResponseStatusException duplicateName() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "A brand with this name already exists");
    }

    private void requireBrandCapacity(String tenantId) {
        long activeBrands = brandRepository.countByTenant_IdAndArchivedAtIsNull(tenantId);
        PlanEntitlementGuard guard = planEntitlementGuardProvider.getIfAvailable();
        if (guard == null) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "PLAN_ENTITLEMENT_UNAVAILABLE: Subscription enforcement is unavailable");
        }
        // The quota controls the absolute number of brands. MULTIBRAND is a
        // separate capability: a plan can have one default brand without
        // allowing the workspace to create another one.
        if (activeBrands >= 1) {
            guard.requireFeature(tenantId, "MULTIBRAND");
        }
        guard.requireQuotaCapacity(tenantId, "MAX_BRANDS", activeBrands);
    }
}
