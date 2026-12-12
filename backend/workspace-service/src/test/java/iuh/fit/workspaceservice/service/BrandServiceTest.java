package iuh.fit.workspaceservice.service;

import feign.FeignException;
import feign.Request;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.dto.request.BrandRequest;
import iuh.fit.workspaceservice.dto.response.BrandResponse;
import iuh.fit.workspaceservice.model.Brand;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.repository.BrandRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.service.billing.PlanEntitlementGuard;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class BrandServiceTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String USER_ID = "user-1";
    private static final String BRAND_ID = "brand-1";

    @Mock
    private BrandRepository brandRepository;
    @Mock
    private TenantRepository tenantRepository;
    @Mock
    private MembershipClient membershipClient;
    @Mock
    private PlanEntitlementGuard planEntitlementGuard;
    @Mock
    private ObjectProvider<PlanEntitlementGuard> planEntitlementGuardProvider;

    private BrandService brandService;

    @BeforeEach
    void setUp() {
        brandService = new BrandService(
                brandRepository,
                tenantRepository,
                new WorkspaceAccessGuard(membershipClient),
                planEntitlementGuardProvider);
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID)).thenReturn(new MemberRoleResponse(
                "ADMIN",
                Map.of("settings", Map.of("access", "SOME", "granted", List.of("settings:general")))));
        when(tenantRepository.findById(TENANT_ID)).thenReturn(Optional.of(Tenant.builder().id(TENANT_ID).build()));
        when(brandRepository.saveAndFlush(any(Brand.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(planEntitlementGuardProvider.getIfAvailable()).thenReturn(planEntitlementGuard);
    }

    private void existingBrand(Brand brand) {
        when(brandRepository.findByIdAndTenant_Id(BRAND_ID, TENANT_ID)).thenReturn(Optional.of(brand));
    }

    private void assertStatus(Runnable action, HttpStatus status) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        exception -> assertThat(exception.getStatusCode()).isEqualTo(status));
    }

    @Test
    void createsBrandWithTrimmedName() {
        BrandResponse brand = brandService.createBrand(TENANT_ID, USER_ID, new BrandRequest("  Acme  ", " "));

        assertThat(brand.name()).isEqualTo("Acme");
        assertThat(brand.logoUrl()).isNull();
        assertThat(brand.isDefault()).isFalse();
        verify(planEntitlementGuard).requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", 0);
    }

    @Test
    void rejectsBrandWhenPlanQuotaIsFull() {
        when(brandRepository.countByTenant_IdAndArchivedAtIsNull(TENANT_ID)).thenReturn(1L);
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN,
                "PLAN_UPGRADE_REQUIRED"))
                .when(planEntitlementGuard).requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", 1L);

        assertStatus(() -> brandService.createBrand(TENANT_ID, USER_ID,
                new BrandRequest("Second brand", null)), HttpStatus.FORBIDDEN);

        verify(brandRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsDuplicateNameInsideTenant() {
        when(brandRepository.existsByTenant_IdAndNameIgnoreCase(TENANT_ID, "Acme")).thenReturn(true);

        assertStatus(() -> brandService.createBrand(TENANT_ID, USER_ID, new BrandRequest("Acme", null)),
                HttpStatus.CONFLICT);
    }

    @Test
    void rejectsBlankName() {
        assertStatus(() -> brandService.createBrand(TENANT_ID, USER_ID, new BrandRequest("   ", null)),
                HttpStatus.BAD_REQUEST);
    }

    @Test
    void regularMemberCannotWrite() {
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID)).thenReturn(new MemberRoleResponse("MEMBER"));

        assertStatus(() -> brandService.createBrand(TENANT_ID, USER_ID, new BrandRequest("Acme", null)),
                HttpStatus.FORBIDDEN);
        verify(brandRepository, never()).saveAndFlush(any());
    }

    @Test
    void missingUserCannotWrite() {
        assertStatus(() -> brandService.createBrand(TENANT_ID, null, new BrandRequest("Acme", null)),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void membershipFailureDeniesWrite() {
        Request request = Request.create(Request.HttpMethod.GET, "http://membership", Map.of(), new byte[0],
                StandardCharsets.UTF_8, null);
        when(membershipClient.getMemberRole(TENANT_ID, USER_ID))
                .thenThrow(new FeignException.NotFound("not a member", request, null, null));

        assertStatus(() -> brandService.createBrand(TENANT_ID, USER_ID, new BrandRequest("Acme", null)),
                HttpStatus.FORBIDDEN);
    }

    @Test
    void brandOfAnotherTenantIsNotFound() {
        when(brandRepository.findByIdAndTenant_Id(BRAND_ID, TENANT_ID)).thenReturn(Optional.empty());

        assertStatus(() -> brandService.updateBrand(TENANT_ID, USER_ID, BRAND_ID, new BrandRequest("Acme", null)),
                HttpStatus.NOT_FOUND);
    }

    @Test
    void settingDefaultClearsThePreviousDefault() {
        existingBrand(Brand.builder().id(BRAND_ID).name("Acme").build());

        BrandResponse brand = brandService.setDefaultBrand(TENANT_ID, USER_ID, BRAND_ID);

        assertThat(brand.isDefault()).isTrue();
        verify(brandRepository).clearDefaultExcept(TENANT_ID, BRAND_ID);
    }

    @Test
    void archivedBrandCannotBecomeDefault() {
        existingBrand(Brand.builder().id(BRAND_ID).archivedAt(LocalDateTime.now()).build());

        assertStatus(() -> brandService.setDefaultBrand(TENANT_ID, USER_ID, BRAND_ID), HttpStatus.BAD_REQUEST);
        verify(brandRepository, never()).clearDefaultExcept(any(), any());
    }

    @Test
    void defaultBrandCannotBeArchived() {
        existingBrand(Brand.builder().id(BRAND_ID).defaultBrand(true).build());

        assertStatus(() -> brandService.archiveBrand(TENANT_ID, USER_ID, BRAND_ID), HttpStatus.BAD_REQUEST);
    }

    @Test
    void archiveAndUnarchive() {
        Brand brand = Brand.builder().id(BRAND_ID).name("Acme").archivedAt(LocalDateTime.now()).build();
        existingBrand(brand);

        assertThat(brandService.unarchiveBrand(TENANT_ID, USER_ID, BRAND_ID).archived()).isFalse();
        verify(planEntitlementGuard).requireQuotaCapacity(TENANT_ID, "MAX_BRANDS", 0);
    }

    @Test
    void defaultBrandPrefersCustomerFacingName() {
        brandService.createDefaultBrand(Tenant.builder().name("Internal").customerFacingName("Acme Shop").build());

        ArgumentCaptor<Brand> saved = ArgumentCaptor.forClass(Brand.class);
        verify(brandRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Acme Shop");
        assertThat(saved.getValue().isDefaultBrand()).isTrue();
    }

    @Test
    void defaultBrandFallsBackToWorkspaceName() {
        brandService.createDefaultBrand(Tenant.builder().name("Internal").customerFacingName(" ").build());

        ArgumentCaptor<Brand> saved = ArgumentCaptor.forClass(Brand.class);
        verify(brandRepository).save(saved.capture());
        assertThat(saved.getValue().getName()).isEqualTo("Internal");
    }

    @Test
    void updateBrandAndSetDefaultAreBlockedWhenSubscriptionExpired() {
        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "SUBSCRIPTION_EXPIRED"))
                .when(planEntitlementGuard).requireActiveSubscription(org.mockito.ArgumentMatchers.eq(TENANT_ID), any());

        assertStatus(() -> brandService.updateBrand(TENANT_ID, USER_ID, BRAND_ID, new BrandRequest("New", null)),
                HttpStatus.FORBIDDEN);
        assertStatus(() -> brandService.setDefaultBrand(TENANT_ID, USER_ID, BRAND_ID),
                HttpStatus.FORBIDDEN);
        verify(brandRepository, never()).saveAndFlush(any());
        verify(brandRepository, never()).clearDefaultExcept(any(), any());
    }

    @Test
    void archiveBrandAllowedDuringExpiredRecoveryAndBlockedWhenSuspended() {
        Brand brand = Brand.builder().id(BRAND_ID).name("Secondary").defaultBrand(false).build();
        existingBrand(brand);

        BrandResponse archived = brandService.archiveBrand(TENANT_ID, USER_ID, BRAND_ID);
        assertThat(archived.archived()).isTrue();
        verify(planEntitlementGuard).requireCleanupOrActiveAccess(TENANT_ID);

        org.mockito.Mockito.doThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "SUBSCRIPTION_SUSPENDED"))
                .when(planEntitlementGuard).requireCleanupOrActiveAccess(TENANT_ID);

        assertStatus(() -> brandService.archiveBrand(TENANT_ID, USER_ID, BRAND_ID), HttpStatus.FORBIDDEN);
    }

    @Test
    void brandMutationsFailClosedWith503WhenGuardUnavailable() {
        when(planEntitlementGuardProvider.getIfAvailable()).thenReturn(null);

        assertStatus(() -> brandService.updateBrand(TENANT_ID, USER_ID, BRAND_ID, new BrandRequest("New", null)),
                HttpStatus.SERVICE_UNAVAILABLE);
        assertStatus(() -> brandService.setDefaultBrand(TENANT_ID, USER_ID, BRAND_ID),
                HttpStatus.SERVICE_UNAVAILABLE);
        assertStatus(() -> brandService.archiveBrand(TENANT_ID, USER_ID, BRAND_ID),
                HttpStatus.SERVICE_UNAVAILABLE);
        verify(brandRepository, never()).saveAndFlush(any());
    }
}
