package iuh.fit.workspaceservice.service;

import iuh.fit.workspaceservice.dto.internal.MemberRoleResponse;
import iuh.fit.workspaceservice.client.MembershipClient;
import iuh.fit.workspaceservice.dto.request.CreateTenantMemberRequest;
import iuh.fit.workspaceservice.dto.request.UpdateWorkspaceSettingsRequest;
import iuh.fit.workspaceservice.dto.response.AdminTenantMemberResponse;
import iuh.fit.workspaceservice.dto.response.TenantMemberResponse;
import iuh.fit.workspaceservice.mapper.TenantMapperImpl;
import iuh.fit.workspaceservice.model.Tenant;
import iuh.fit.workspaceservice.model.TenantMode;
import iuh.fit.workspaceservice.model.TenantStatus;
import iuh.fit.workspaceservice.repository.TenantRepository;
import iuh.fit.workspaceservice.support.JacksonTestConfig;
import iuh.fit.workspaceservice.support.RedisTestConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Phase 5 (xoÃ¡ vÃ  khÃ´i phá»¥c) â€” nhÃ¡nh OWNER tá»± xoÃ¡ (deleteWorkspace) + lÃµi dÃ¹ng chung
 * (scheduleForDeletion) + "Quyáº¿t Ä‘á»‹nh 7" Ã¡p dá»¥ng cho DELETING/DELETED: getTenantsByUserId
 * khÃ´ng Ä‘Æ°á»£c lá»c theo status á»Ÿ báº¥t ká»³ vÃ²ng Ä‘á»i nÃ o.
 */
@DataJpaTest
@Import({TenantService.class, BrandService.class, WorkspaceAccessGuard.class, TenantCacheEvictor.class, TenantMapperImpl.class, RedisTestConfig.class, JacksonTestConfig.class})
@ActiveProfiles("test")
class TenantServiceTest {

    private static final FakeMembershipClient FAKE_MEMBERSHIP_CLIENT = new FakeMembershipClient();

    @Autowired
    private TenantService tenantService;
    @Autowired
    private TenantRepository tenantRepository;
    @TestBean(methodName = "membershipClientOverride")
    private MembershipClient membershipClient;

    static MembershipClient membershipClientOverride() {
        return FAKE_MEMBERSHIP_CLIENT;
    }

    @Test
    void workspaceSettingsPersistNamedTimezoneAndRejectInvalidUpdates() {
        Tenant tenant = save("Workspace Timezone", TenantStatus.ACTIVE);
        UpdateWorkspaceSettingsRequest request = new UpdateWorkspaceSettingsRequest();
        request.setTimezone(" Asia/Tokyo ");

        assertThat(tenantService.updateWorkspaceSettings(tenant.getId(), request).getTimezone())
                .isEqualTo("Asia/Tokyo");
        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getTimezone())
                .isEqualTo("Asia/Tokyo");

        for (String invalid : List.of("Asia/Unknown", "+07:00", " ")) {
            request.setTimezone(invalid);
            assertThatThrownBy(() -> tenantService.updateWorkspaceSettings(tenant.getId(), request))
                    .isInstanceOfSatisfying(ResponseStatusException.class, error -> {
                        assertThat(error.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
                        assertThat(error.getReason()).startsWith("INVALID_WORKSPACE_TIMEZONE");
                    });
        }
    }

    @Test
    void deleteWorkspaceRejectsWrongConfirmName() {
        Tenant tenant = save("My Workspace", TenantStatus.ACTIVE);

        assertThatThrownBy(() -> tenantService.deleteWorkspace(tenant.getId(), "wrong name"))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Confirmation name");

        assertThat(tenantRepository.findById(tenant.getId()).orElseThrow().getStatus())
                .isEqualTo(TenantStatus.ACTIVE);
    }

    @Test
    void deleteWorkspaceTransitionsToDeletingOnCorrectConfirmName() {
        Tenant tenant = save("My Workspace", TenantStatus.ACTIVE);

        tenantService.deleteWorkspace(tenant.getId(), "my workspace"); // khÃ´ng phÃ¢n biá»‡t hoa/thÆ°á»ng

        Tenant reloaded = tenantRepository.findById(tenant.getId()).orElseThrow();
        assertThat(reloaded.getStatus()).isEqualTo(TenantStatus.DELETING);
        assertThat(reloaded.isDeleted()).isTrue();
        assertThat(reloaded.getDeletedAt())
                .as("deletedAt lÃ  má»‘c Háº¾T Háº N trong tÆ°Æ¡ng lai, khÃ´ng pháº£i má»‘c Ä‘Ã£ xoÃ¡")
                .isAfter(LocalDateTime.now());
    }

    @Test
    void scheduleForDeletionRejectsATenantAlreadyBeingDeleted() {
        Tenant tenant = save("Already Deleting", TenantStatus.DELETING);

        assertThatThrownBy(() -> tenantService.scheduleForDeletion(tenant.getId()))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("already");
    }

    @Test
    void getTenantsByUserIdDoesNotFilterByLifecycleStatus() {
        // Quyáº¿t Ä‘á»‹nh 7: chá»§ sá»Ÿ há»¯u pháº£i tháº¥y tenant cÃ²n trong háº¡n khÃ´i phá»¥c láº«n Ä‘Ã£ bá»‹ xoÃ¡ vÄ©nh
        // viá»…n, Ä‘á»ƒ biáº¿t cÃ²n cÆ¡ há»™i khÃ´i phá»¥c hay Ä‘Ã£ quÃ¡ háº¡n â€” khÃ´ng Ä‘Æ°á»£c lá»c máº¥t á»Ÿ báº¥t ká»³ bÆ°á»›c
        // nÃ o cá»§a vÃ²ng Ä‘á»i.
        Tenant deleting = save("Deleting Tenant", TenantStatus.DELETING);
        Tenant deleted = save("Deleted Tenant", TenantStatus.DELETED);
        Tenant active = save("Active Tenant", TenantStatus.ACTIVE);

        FAKE_MEMBERSHIP_CLIENT.memberships = List.of(
                membershipOf(deleting.getId()), membershipOf(deleted.getId()), membershipOf(active.getId()));

        List<Tenant> result = tenantService.getTenantsByUserId("owner-user");

        assertThat(result).extracting(Tenant::getId)
                .containsExactlyInAnyOrder(deleting.getId(), deleted.getId(), active.getId());
        assertThat(result).extracting(Tenant::getStatus)
                .containsExactlyInAnyOrder(TenantStatus.DELETING, TenantStatus.DELETED, TenantStatus.ACTIVE);
    }

    private TenantMemberResponse membershipOf(String tenantId) {
        return TenantMemberResponse.builder().tenantId(tenantId).build();
    }

    private Tenant save(String name, TenantStatus status) {
        return tenantRepository.save(Tenant.builder()
                .name(name)
                .slug(name.toLowerCase().replace(" ", "-") + "-" + UUID.randomUUID())
                .status(status)
                .activeMode(TenantMode.RAG_MODE)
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

        volatile List<TenantMemberResponse> memberships = List.of();

        @Override
        public TenantMemberResponse createTenantMember(CreateTenantMemberRequest request) {
            throw new UnsupportedOperationException("not used by these tests");
        }

        @Override
        public List<TenantMemberResponse> getMembershipsByUserId(String userId) {
            return memberships;
        }

        @Override
        public List<AdminTenantMemberResponse> getTeammatesByTenant(String tenantId) {
            throw new UnsupportedOperationException("not used by these tests");
        }
    }
}
