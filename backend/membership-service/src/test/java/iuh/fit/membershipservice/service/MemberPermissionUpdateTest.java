package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.request.UpdateMemberPermissionsRequest;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;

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
class MemberPermissionUpdateTest {

    private static final String TENANT_ID = "tenant-1";

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private IdentityClient identityClient;
    @Mock
    private MemberCacheEvictor memberCacheEvictor;
    @Mock
    private TenantCustomRoleRepository customRoleRepository;

    private MemberService service;

    @BeforeEach
    void setUp() {
        MemberAccessService access = new MemberAccessService(memberRepository, new AuthorizationService(new RoleDefaults()));
        service = new MemberService(memberRepository, redisTemplate, identityClient, new RoleDefaults(), access,
                memberCacheEvictor, null, null, customRoleRepository);
    }

    private TenantMember member(String id, MembershipRole role, Map<String, Object> permissions) {
        TenantMember member = TenantMember.builder()
                .id(id)
                .tenantId(TENANT_ID)
                .userId("user-" + id)
                .role(role)
                .status(MembershipStatus.ACTIVE)
                .customPermissions(permissions)
                .build();
        when(memberRepository.findById(id)).thenReturn(Optional.of(member));
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, "user-" + id)).thenReturn(Optional.of(member));
        return member;
    }

    private UpdateMemberPermissionsRequest role(MembershipRole role) {
        UpdateMemberPermissionsRequest request = new UpdateMemberPermissionsRequest();
        request.setRole(role);
        return request;
    }

    private void assertRejected(String memberId, String callerId, UpdateMemberPermissionsRequest request, ErrorCode code) {
        assertThatThrownBy(() -> service.updateMemberPermissions(memberId, callerId, request))
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(code));
        verify(memberRepository, never()).save(any());
    }

    @Test
    void agentCannotPromoteThemselves() {
        member("agent", MembershipRole.AGENT, null);

        assertRejected("agent", "user-agent", role(MembershipRole.OWNER), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void outsiderCannotChangeAMember() {
        member("agent", MembershipRole.AGENT, null);
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, "outsider")).thenReturn(Optional.empty());

        assertRejected("agent", "outsider", role(MembershipRole.OWNER), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void missingCallerIsRejected() {
        member("agent", MembershipRole.AGENT, null);

        assertRejected("agent", null, role(MembershipRole.ADMIN), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void ownerRoleCannotBeSetHere() {
        member("owner", MembershipRole.OWNER, null);
        member("agent", MembershipRole.AGENT, null);

        assertRejected("agent", "user-owner", role(MembershipRole.OWNER), ErrorCode.OWNER_ROLE_NOT_ASSIGNABLE);
    }

    @Test
    void ownerCannotBeEditedHere() {
        member("owner", MembershipRole.OWNER, null);
        member("admin", MembershipRole.ADMIN, null);

        assertRejected("owner", "user-admin", role(MembershipRole.AGENT), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void managerCannotEditThemselves() {
        member("admin", MembershipRole.ADMIN, null);

        UpdateMemberPermissionsRequest request = new UpdateMemberPermissionsRequest();
        request.setCustomPermissions(Map.of("settings", Map.of("access", "ALL")));

        assertRejected("admin", "user-admin", request, ErrorCode.UNAUTHORIZED);
    }

    @Test
    void customManagerCannotTouchAdmins() {
        member("manager", MembershipRole.CUSTOM,
                Map.of("settings", Map.of("access", "SOME", "granted", List.of("settings:teammates"))));
        member("admin", MembershipRole.ADMIN, null);
        member("agent", MembershipRole.AGENT, null);

        assertRejected("admin", "user-manager", role(MembershipRole.AGENT), ErrorCode.UNAUTHORIZED);
        assertRejected("agent", "user-manager", role(MembershipRole.ADMIN), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void adminChangesAMemberAndCachesAreCleared() {
        member("admin", MembershipRole.ADMIN, null);
        TenantMember agent = member("agent", MembershipRole.AGENT, null);

        service.updateMemberPermissions("agent", "user-admin", role(MembershipRole.MEMBER));

        assertThat(agent.getRole()).isEqualTo(MembershipRole.MEMBER);
        verify(memberRepository).save(agent);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-agent");
    }

    @Test
    void switchingBetweenCustomRolesDropsOldOverridesAndUsesNewRolePermissions() {
        member("admin", MembershipRole.ADMIN, null);
        TenantMember teammate = member("agent", MembershipRole.CUSTOM,
                Map.of("automation", Map.of("access", "ALL")));
        teammate.setCustomRole(customRole("role-a", Map.of("automation", Map.of("access", "ALL"))));
        Map<String, Object> newPermissions = Map.of("automation", Map.of("access", "NONE"));
        TenantCustomRole roleB = customRole("role-b", newPermissions);

        UpdateMemberPermissionsRequest request = role(MembershipRole.CUSTOM);
        request.setCustomRoleId("role-b");
        service.updateMemberPermissions("agent", "user-admin", request);

        assertThat(teammate.getCustomRole()).isSameAs(roleB);
        assertThat(teammate.getCustomPermissions()).isNull();
        assertThat(new RoleDefaults().resolve(teammate)).isEqualTo(newPermissions);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-agent");
    }

    @Test
    void savingTheSameCustomRoleKeepsUnchangedOverrides() {
        member("admin", MembershipRole.ADMIN, null);
        Map<String, Object> overrides = Map.of("automation", Map.of("access", "ALL"));
        TenantMember teammate = member("agent", MembershipRole.CUSTOM, overrides);
        teammate.setCustomRole(customRole("role-a", Map.of()));
        // Re-resolve to a different object for the same persisted ID.
        customRole("role-a", Map.of("automation", Map.of("access", "NONE")));

        UpdateMemberPermissionsRequest request = role(MembershipRole.CUSTOM);
        request.setCustomRoleId("role-a");
        service.updateMemberPermissions("agent", "user-admin", request);

        assertThat(teammate.getCustomPermissions()).isEqualTo(overrides);
    }

    @Test
    void explicitClearCustomPermissionsRestoresAssignedRolePermissions() {
        member("admin", MembershipRole.ADMIN, null);
        Map<String, Object> rolePermissions = Map.of("automation", Map.of("access", "NONE"));
        TenantMember teammate = member("agent", MembershipRole.CUSTOM,
                Map.of("automation", Map.of("access", "ALL")));
        teammate.setCustomRole(customRole("role-a", rolePermissions));

        UpdateMemberPermissionsRequest request = role(MembershipRole.CUSTOM);
        request.setCustomRoleId("role-a");
        request.setClearCustomPermissions(true);
        service.updateMemberPermissions("agent", "user-admin", request);

        assertThat(teammate.getCustomPermissions()).isNull();
        assertThat(new RoleDefaults().resolve(teammate)).isEqualTo(rolePermissions);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-agent");
    }

    private TenantCustomRole customRole(String id, Map<String, Object> permissions) {
        TenantCustomRole role = TenantCustomRole.builder().id(id).tenantId(TENANT_ID)
                .name(id).permissions(permissions).build();
        when(customRoleRepository.findById(id)).thenReturn(Optional.of(role));
        return role;
    }

    @Test
    void unknownMemberIsReported() {
        when(memberRepository.findById("missing")).thenReturn(Optional.empty());

        assertRejected("missing", "user-admin", role(MembershipRole.AGENT), ErrorCode.MEMBER_NOT_EXISTED);
    }
}
