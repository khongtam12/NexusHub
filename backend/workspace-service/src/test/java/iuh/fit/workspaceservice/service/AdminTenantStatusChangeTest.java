package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.client.AdminAuditClient;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.AdminTenantResponse;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import iuh.fit.workspaceservice.mapper.TenantMapperImpl;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.security.AdminActor;
import iuh.fit.workspaceservice.security.AdminAuditRecorder;
import iuh.fit.workspaceservice.security.AdminSystemRole;
import iuh.fit.workspaceservice.support.FakeAdminAuditClient;
import iuh.fit.workspaceservice.support.JacksonTestConfig;
import iuh.fit.workspaceservice.support.RedisTestConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.transaction.TestTransaction;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import({AdminTenantService.class, BrandService.class, TenantService.class, AdminAuditRecorder.class,
        TenantCacheEvictor.class, TenantMapperImpl.class, RedisTestConfig.class, JacksonTestConfig.class})
@ActiveProfiles("test")
class AdminTenantStatusChangeTest {

    private static final AdminActor ACTOR =
            new AdminActor("actor-1", "actor@nexushub.test", AdminSystemRole.SUPER_ADMIN);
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

    static MembershipClient membershipClientOverride() {
        return FAKE_MEMBERSHIP_CLIENT;
    }

    static AdminAuditClient adminAuditClientOverride() {
        return FAKE_AUDIT_CLIENT;
    }

    @BeforeEach
    void setUp() {
        FAKE_AUDIT_CLIENT.throwOnCall = false;
        FAKE_AUDIT_CLIENT.lastRequest = null;
    }

    @Test
    void suspendsActiveTenantAndRecordsAudit() {
        Tenant tenant = save("Suspend Me", TenantStatus.ACTIVE);

        AdminTenantResponse result = adminTenantService.changeStatus(
                tenant.getId(), TenantStatus.SUSPENDED, "vi pham dieu khoan", ACTOR);

        assertThat(result.status()).isEqualTo(TenantStatus.SUSPENDED);
        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.SUSPENDED);

        assertThat(FAKE_AUDIT_CLIENT.lastRequest).isNotNull();
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.action().name()).isEqualTo("SUSPEND_TENANT");
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.targetId()).isEqualTo(tenant.getId());
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.valueBefore()).isEqualTo("ACTIVE");
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.valueAfter()).isEqualTo("SUSPENDED");
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.actorUserId()).isEqualTo("actor-1");
    }

    @Test
    void activatesSuspendedTenantAndRecordsAudit() {
        Tenant tenant = save("Activate Me", TenantStatus.SUSPENDED);

        adminTenantService.changeStatus(tenant.getId(), TenantStatus.ACTIVE, "khieu nai duoc chap nhan", ACTOR);

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.action().name()).isEqualTo("ACTIVATE_TENANT");
    }

    @Test
    void rejectsMissingReason() {
        Tenant tenant = save("No Reason", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> adminTenantService.changeStatus(tenant.getId(), TenantStatus.SUSPENDED, "  ", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("reason");
    }

    @Test
    void rejectsMissingStatusInsteadOfThrowingNullPointerException() {
        Tenant tenant = save("No Status", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> adminTenantService.changeStatus(tenant.getId(), null, "thieu status", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("status is required");

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void rejectsUnsupportedTargetStatus() {
        Tenant tenant = save("Bad Target", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> adminTenantService.changeStatus(
                tenant.getId(), TenantStatus.DELETING, "thu chuyen sai trang thai", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unsupported status");
    }

    @Test
    void rejectsChangingTenantInADifferentLifecycleState() {
        Tenant tenant = save("Already Deleting", TenantStatus.DELETING);

        assertThatThrownBy(() -> adminTenantService.changeStatus(
                tenant.getId(), TenantStatus.ACTIVE, "thu hoi sinh sai cach", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("DELETING");

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.DELETING);
    }

    @Test
    void rejectsUnknownTenant() {
        assertThatThrownBy(() -> adminTenantService.changeStatus(
                "does-not-exist", TenantStatus.SUSPENDED, "ly do", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not found");
    }

    @Test
    void rollsBackTenantStatusWhenAuditWriteFails() {
        Tenant tenant = save("Audit Failure", TenantStatus.ACTIVE);
        TestTransaction.flagForCommit();
        TestTransaction.end();
        TestTransaction.start();

        FAKE_AUDIT_CLIENT.throwOnCall = true;

        assertThatThrownBy(() -> adminTenantService.changeStatus(
                tenant.getId(), TenantStatus.SUSPENDED, "se that bai", ACTOR))
                .isInstanceOf(IllegalStateException.class);

        TestTransaction.flagForRollback();
        TestTransaction.end();
        TestTransaction.start();

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .as("tenant không được đổi trạng thái khi ghi audit thất bại")
                .isEqualTo(TenantStatus.ACTIVE);
    }

    private Tenant save(String name, TenantStatus status) {
        return tenantRepository.save(Tenant.builder()
                .name(name)
                .slug(name.toLowerCase().replace(" ", "-") + "-" + UUID.randomUUID())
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

        @Override
        public TenantMemberResponse createTenantMember(CreateTenantMemberRequest request) {
            throw new UnsupportedOperationException("not used by AdminTenantService.changeStatus");
        }

        @Override
        public List<TenantMemberResponse> getMembershipsByUserId(String userId) {
            throw new UnsupportedOperationException("not used by AdminTenantService.changeStatus");
        }

        @Override
        public List<AdminTenantMemberResponse> getTeammatesByTenant(String tenantId) {
            throw new UnsupportedOperationException("not used by AdminTenantService.changeStatus");
        }
    }
}
