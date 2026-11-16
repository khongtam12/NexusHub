package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantDetailResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantResponse;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import iuh.fit.workspaceservice.mapper.TenantMapperImpl;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.support.FakeAdminAuditClient;
import iuh.fit.workspaceservice.support.JacksonTestConfig;
import iuh.fit.workspaceservice.support.RedisTestConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Không dùng Mockito (chưa có sẵn trên classpath test của workspace-service) — MembershipClient
 * và AdminAuditClient thật đều là FeignClient (đòi hỏi hạ tầng Feign mà @DataJpaTest không
 * dựng), nên không thể chỉ @Import thêm bean giả: Spring vẫn cố khởi tạo bean Feign thật và lỗi
 * ngay từ đầu. Dùng @TestBean (Spring 7, không cần Mockito) để THAY THẾ hẳn bean gốc bằng fake,
 * thay vì thêm một bean cạnh tranh. AdminAuditRecorder không phải FeignClient (chỉ phụ thuộc
 * một cái) nên @Import bình thường được, miễn AdminAuditClient nó cần đã được thay thế trước.
 */
@DataJpaTest
@Import({AdminTenantService.class, BrandService.class, TenantService.class, AdminAuditRecorder.class,
        TenantCacheEvictor.class, TenantMapperImpl.class, RedisTestConfig.class, JacksonTestConfig.class})
@ActiveProfiles("test")
class AdminTenantSearchTest {

    private static final PageRequest FIRST_PAGE = PageRequest.of(0, 10, Sort.by("name"));
    private static final FakeMembershipClient FAKE_MEMBERSHIP_CLIENT = new FakeMembershipClient();
    private static final FakeAdminAuditClient FAKE_AUDIT_CLIENT = new FakeAdminAuditClient();

    @Autowired
    private AdminTenantService adminTenantService;
    @Autowired
    private TenantRepository tenantRepository;
    @TestBean(methodName = "membershipClientOverride")
    private MembershipClient membershipClient;
    @TestBean(methodName = "adminAuditClientOverride")
    private AdminAuditClient adminAuditClient;

    private Tenant activeAlpha;

    static MembershipClient membershipClientOverride() {
        return FAKE_MEMBERSHIP_CLIENT;
    }

    static AdminAuditClient adminAuditClientOverride() {
        return FAKE_AUDIT_CLIENT;
    }

    @BeforeEach
    void setUp() {
        FAKE_MEMBERSHIP_CLIENT.throwOnCall = false;
        FAKE_MEMBERSHIP_CLIENT.teammates = List.of();

        activeAlpha = save("Alpha Support", "alpha-support", TenantStatus.ACTIVE);
        save("Beta Sales", "beta-sales", TenantStatus.SUSPENDED);
        save("Gamma Alpha Reseller", "gamma-alpha-reseller", TenantStatus.ACTIVE);
        save("Delta Deleting", "delta-deleting", TenantStatus.DELETING);
    }

    @Test
    void listsEveryTenantWhenNoFilterGiven() {
        assertThat(adminTenantService.search(null, null, FIRST_PAGE).getTotalElements()).isEqualTo(4);
    }

    @Test
    void searchesByNameOrSlugFragmentCaseInsensitively() {
        Page<AdminTenantResponse> byName = adminTenantService.search("alpha", null, FIRST_PAGE);
        assertThat(byName.getTotalElements()).isEqualTo(2);
        assertThat(byName.getContent()).extracting(AdminTenantResponse::name)
                .containsExactlyInAnyOrder("Alpha Support", "Gamma Alpha Reseller");

        Page<AdminTenantResponse> bySlug = adminTenantService.search("beta-sales", null, FIRST_PAGE);
        assertThat(bySlug.getTotalElements()).isEqualTo(1);
    }

    @Test
    void filtersByStatus() {
        Page<AdminTenantResponse> deleting = adminTenantService.search(null, TenantStatus.DELETING, FIRST_PAGE);
        assertThat(deleting.getTotalElements()).isEqualTo(1);
        assertThat(deleting.getContent().get(0).name()).isEqualTo("Delta Deleting");
    }

    @Test
    void combinesQueryAndStatusFilter() {
        Page<AdminTenantResponse> result =
                adminTenantService.search("alpha", TenantStatus.ACTIVE, FIRST_PAGE);
        assertThat(result.getTotalElements()).isEqualTo(2);
    }

    @Test
    void paginates() {
        Page<AdminTenantResponse> firstPage =
                adminTenantService.search(null, null, PageRequest.of(0, 2, Sort.by("name")));
        assertThat(firstPage.getContent()).hasSize(2);
        assertThat(firstPage.getTotalPages()).isEqualTo(2);
    }

    @Test
    void detailReturnsMembersAndOwnerWhenMembershipServiceIsUp() {
        FAKE_MEMBERSHIP_CLIENT.teammates = List.of(
                new AdminTenantMemberResponse("m-1", "owner-user", "Owner Name", "owner@nexushub.test",
                        "OWNER", "ACTIVE", LocalDateTime.now()),
                new AdminTenantMemberResponse("m-2", "agent-user", "Agent Name", "agent@nexushub.test",
                        "AGENT", "ACTIVE", LocalDateTime.now()));

        AdminTenantDetailResponse detail = adminTenantService.getById(activeAlpha.getId());

        assertThat(detail.membersUnavailable()).isFalse();
        assertThat(detail.members()).hasSize(2);
        assertThat(detail.owner()).isNotNull();
        assertThat(detail.owner().role()).isEqualTo("OWNER");
        assertThat(detail.owner().userId()).isEqualTo("owner-user");
        assertThat(detail.tenant().id()).isEqualTo(activeAlpha.getId());
    }

    @Test
    void detailDegradesGracefullyWhenMembershipServiceIsDown() {
        FAKE_MEMBERSHIP_CLIENT.throwOnCall = true;

        AdminTenantDetailResponse detail = adminTenantService.getById(activeAlpha.getId());

        assertThat(detail.membersUnavailable()).isTrue();
        assertThat(detail.members()).isEmpty();
        assertThat(detail.owner()).isNull();
        // Tenant vẫn phải trả về đúng dù membership-service chết — không để cả endpoint hỏng theo.
        assertThat(detail.tenant().id()).isEqualTo(activeAlpha.getId());
    }

    @Test
    void detailThrowsForUnknownTenant() {
        assertThatThrownBy(() -> adminTenantService.getById("does-not-exist"))
                .hasMessageContaining("not found");
    }

    private Tenant save(String name, String slug, TenantStatus status) {
        return tenantRepository.save(Tenant.builder()
                .name(name)
                .slug(slug + "-" + UUID.randomUUID())
                .status(status)
                .activeMode(TenantMode.RAG_MODE)
                .maxAgents(5)
                .maxChannels(10)
                .maxKbSizeMb(1024)
                .build());
    }

    static class FakeMembershipClient implements MembershipClient {
        @Override
        public String getAgentId(String userId, String tenantId) {
            return "agent-" + userId;
        }

        @Override
        public MemberRoleResponse getMemberRole(String tenantId, String userId) {
            throw new UnsupportedOperationException();
        }

        volatile boolean throwOnCall = false;
        volatile List<AdminTenantMemberResponse> teammates = List.of();

        @Override
        public TenantMemberResponse createTenantMember(CreateTenantMemberRequest request) {
            throw new UnsupportedOperationException("not used by AdminTenantService");
        }

        @Override
        public List<TenantMemberResponse> getMembershipsByUserId(String userId) {
            throw new UnsupportedOperationException("not used by AdminTenantService");
        }

        @Override
        public List<AdminTenantMemberResponse> getTeammatesByTenant(String tenantId) {
            if (throwOnCall) {
                throw new RuntimeException("membership-service unreachable");
            }
            return teammates;
        }
    }
}
