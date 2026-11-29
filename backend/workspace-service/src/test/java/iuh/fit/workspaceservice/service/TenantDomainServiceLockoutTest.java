package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import iuh.fit.workspaceservice.mapper.TenantMapperImpl;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantDomain;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantDomainRepository;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.support.JacksonTestConfig;
import iuh.fit.workspaceservice.support.RedisTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Widget cÃ´ng khai khÃ´ng Ä‘Æ°á»£c hoáº¡t Ä‘á»™ng cho tenant bá»‹ khoÃ¡, dÃ¹ domain Ä‘Ã£ verify hay appId
 * Ä‘Ãºng. TenantDomainService phá»¥ thuá»™c TenantService
 * (chá»‰ dÃ¹ng á»Ÿ getAppIdByTenantId, khÃ´ng liÃªn quan tá»›i test nÃ y) nÃªn pháº£i dá»±ng Ä‘á»§ Ä‘á»“ chÆ¡i cá»§a nÃ³
 * (MembershipClient, Redis, Jackson) Ä‘á»ƒ @DataJpaTest táº¡o Ä‘Æ°á»£c bean, dÃ¹ khÃ´ng dÃ¹ng tá»›i.
 */
@DataJpaTest
@Import({TenantDomainService.class, TenantService.class, BrandService.class, WorkspaceAccessGuard.class, TenantCacheEvictor.class,
        TenantMapperImpl.class, RedisTestConfig.class, JacksonTestConfig.class})
@ActiveProfiles("test")
class TenantDomainServiceLockoutTest {

    @Autowired
    private TenantDomainService tenantDomainService;
    @Autowired
    private TenantRepository tenantRepository;
    @Autowired
    private TenantDomainRepository tenantDomainRepository;
    @TestBean(methodName = "membershipClientOverride")
    private MembershipClient membershipClient;

    static MembershipClient membershipClientOverride() {
        return new UnusedMembershipClient();
    }

    @Test
    void activeTenantResolvesNormallyByAppId() {
        Tenant tenant = saveTenant("active-app", TenantStatus.ACTIVE);

        assertThat(tenantDomainService.getTenantIdByAppId("active-app")).contains(tenant.getId());
    }

    @Test
    void suspendedTenantIsTreatedAsAppIdNotFound() {
        saveTenant("locked-app", TenantStatus.SUSPENDED);

        assertThat(tenantDomainService.getTenantIdByAppId("locked-app")).isEmpty();
    }

    @Test
    void verifiedDomainOfSuspendedTenantIsRejected() {
        Tenant tenant = saveTenant("locked-domain-app", TenantStatus.SUSPENDED);
        tenantDomainRepository.save(TenantDomain.builder()
                .tenant(tenant)
                .domain("widget.example.com")
                .isCustom(true)
                .isVerified(true)
                .build());

        assertThat(tenantDomainService.isDomainVerifiedForApp("locked-domain-app", "https://widget.example.com"))
                .isFalse();
    }

    @Test
    void verifiedDomainOfActiveTenantStillWorks() {
        Tenant tenant = saveTenant("active-domain-app", TenantStatus.ACTIVE);
        tenantDomainRepository.save(TenantDomain.builder()
                .tenant(tenant)
                .domain("widget.example.com")
                .isCustom(true)
                .isVerified(true)
                .build());

        assertThat(tenantDomainService.isDomainVerifiedForApp("active-domain-app", "https://widget.example.com"))
                .isTrue();
    }

    private Tenant saveTenant(String appId, TenantStatus status) {
        return tenantRepository.save(Tenant.builder()
                .name(appId)
                .slug(appId + "-" + UUID.randomUUID())
                .appId(appId)
                .status(status)
                .activeMode(TenantMode.RAG_MODE)
                .build());
    }

    private static final class UnusedMembershipClient implements MembershipClient {
        @Override
        public String getAgentId(String userId, String tenantId) {
            throw new UnsupportedOperationException("Not used in this test");
        }

        @Override
        public MemberRoleResponse getMemberRole(String tenantId, String userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public TenantMemberResponse createTenantMember(CreateTenantMemberRequest request) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<TenantMemberResponse> getMembershipsByUserId(String userId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<AdminTenantMemberResponse> getTeammatesByTenant(String tenantId) {
            throw new UnsupportedOperationException();
        }
    }
}
