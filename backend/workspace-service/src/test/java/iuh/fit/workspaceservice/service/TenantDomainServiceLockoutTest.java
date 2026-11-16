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
 * Widget công khai không được hoạt động cho tenant bị khoá, dù domain đã verify hay appId
 * đúng. TenantDomainService phụ thuộc TenantService
 * (chỉ dùng ở getAppIdByTenantId, không liên quan tới test này) nên phải dựng đủ đồ chơi của nó
 * (MembershipClient, Redis, Jackson) để @DataJpaTest tạo được bean, dù không dùng tới.
 */
@DataJpaTest
@Import({TenantDomainService.class, TenantService.class, BrandService.class, TenantCacheEvictor.class,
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
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024)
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
