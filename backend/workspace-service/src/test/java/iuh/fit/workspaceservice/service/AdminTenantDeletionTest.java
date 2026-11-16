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

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DataJpaTest
@Import({AdminTenantService.class, BrandService.class, TenantService.class, AdminAuditRecorder.class,
        TenantCacheEvictor.class, TenantMapperImpl.class, RedisTestConfig.class, JacksonTestConfig.class})
@ActiveProfiles("test")
class AdminTenantDeletionTest {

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
    void adminDeleteTransitionsToDeletingAndRecordsAudit() {
        Tenant tenant = save("Delete Me", TenantStatus.ACTIVE);

        AdminTenantResponse result = adminTenantService.delete(tenant.getId(), "yeu cau cua khach hang", ACTOR);

        assertThat(result.status()).isEqualTo(TenantStatus.DELETING);
        Tenant reloaded = tenantRepository.findById(tenant.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(TenantStatus.DELETING);
        assertThat(reloaded.isDeleted()).isTrue();
        assertThat(reloaded.getDeletedAt()).isAfter(LocalDateTime.now());

        assertThat(FAKE_AUDIT_CLIENT.lastRequest.action().name()).isEqualTo("DELETE_TENANT");
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.valueBefore()).isEqualTo("ACTIVE");
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.valueAfter()).isEqualTo("DELETING");
    }

    @Test
    void adminDeleteRejectsMissingReason() {
        Tenant tenant = save("No Reason", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> adminTenantService.delete(tenant.getId(), " ", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("reason");

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void adminDeleteRejectsATenantAlreadyBeingDeleted() {
        Tenant tenant = save("Twice Deleted", TenantStatus.DELETING);

        assertThatThrownBy(() -> adminTenantService.delete(tenant.getId(), "lam lai", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already");
    }

    @Test
    void rollsBackTheDeletingTransitionWhenAuditWriteFails() {
        Tenant tenant = save("Audit Failure On Delete", TenantStatus.ACTIVE);
        TestTransaction.flagForCommit();
        TestTransaction.end();
        TestTransaction.start();

        FAKE_AUDIT_CLIENT.throwOnCall = true;

        assertThatThrownBy(() -> adminTenantService.delete(tenant.getId(), "se that bai", ACTOR))
                .isInstanceOf(IllegalStateException.class);

        TestTransaction.flagForRollback();
        TestTransaction.end();
        TestTransaction.start();

        Tenant reloaded = tenantRepository.findById(tenant.getId()).orElseThrow();
        assertThat(reloaded.getStatus())
                .as("scheduleForDeletion() ở TenantService phải rollback cùng transaction với audit")
                .isEqualTo(TenantStatus.ACTIVE);
        assertThat(reloaded.isDeleted()).isFalse();
    }

    @Test
    void adminRestoreReturnsToActiveWithinTheWindow() {
        Tenant tenant = save("Restore Me", TenantStatus.DELETING);
        tenant.setDeletedAt(LocalDateTime.now().plusDays(5));
        tenant = tenantRepository.save(tenant);

        AdminTenantResponse result = adminTenantService.restore(tenant.getId(), "khieu nai duoc chap nhan", ACTOR);

        assertThat(result.status()).isEqualTo(TenantStatus.ACTIVE);
        Tenant reloaded = tenantRepository.findById(tenant.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(TenantStatus.ACTIVE);
        assertThat(reloaded.isDeleted()).isFalse();
        assertThat(reloaded.getDeletedAt()).isNull();
        assertThat(FAKE_AUDIT_CLIENT.lastRequest.action().name()).isEqualTo("RESTORE_TENANT");
    }

    @Test
    void adminRestoreRejectsATenantThatIsAlreadyPermanentlyDeleted() {
        Tenant tenant = save("Too Late", TenantStatus.DELETED);

        assertThatThrownBy(() -> adminTenantService.restore(tenant.getId(), "qua tre", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("expired");
    }

    @Test
    void adminRestoreRejectsATenantPastDeletedAtEvenBeforeThePurgeSchedulerRuns() {
        Tenant tenant = save("Expired But Still Deleting", TenantStatus.DELETING);
        tenant.setDeletedAt(LocalDateTime.now().minusMinutes(1));
        String tenantId = tenantRepository.save(tenant).getId();

        assertThatThrownBy(() -> adminTenantService.restore(tenantId, "qua han", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("expired");

        assertThat(tenantRepository.findById(tenantId).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.DELETING);
    }

    @Test
    void adminRestoreAllowsATenantWithNoDeletedAtSetYet() {
        Tenant tenant = save("Legacy Deleting No DeletedAt", TenantStatus.DELETING);
        tenant.setDeletedAt(null);
        String tenantId = tenantRepository.save(tenant).getId();

        AdminTenantResponse result = adminTenantService.restore(tenantId, "du lieu cu", ACTOR);

        assertThat(result.status()).isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void adminRestoreRejectsATenantThatWasNeverScheduledForDeletion() {
        Tenant tenant = save("Never Deleted", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> adminTenantService.restore(tenant.getId(), "nham lan", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("not scheduled");
    }

    @Test
    void adminRestoreRejectsMissingReason() {
        Tenant tenant = save("No Reason Restore", TenantStatus.DELETING);

        assertThatThrownBy(() -> adminTenantService.restore(tenant.getId(), "", ACTOR))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("reason");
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
            throw new UnsupportedOperationException("not used by these tests");
        }

        @Override
        public List<TenantMemberResponse> getMembershipsByUserId(String userId) {
            throw new UnsupportedOperationException("not used by these tests");
        }

        @Override
        public List<AdminTenantMemberResponse> getTeammatesByTenant(String tenantId) {
            throw new UnsupportedOperationException("not used by these tests");
        }
    }
}
