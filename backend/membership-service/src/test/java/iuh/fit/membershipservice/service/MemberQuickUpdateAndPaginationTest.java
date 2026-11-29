package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.dto.request.QuickUpdateTeammateRequest;
import iuh.fit.membershipservice.dto.response.PagedTeammatesResponse;
import iuh.fit.membershipservice.dto.response.TeamInboxSummaryDto;
import iuh.fit.membershipservice.dto.response.TeammateResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MemberQuickUpdateAndPaginationTest {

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
    private ConversationClient conversationClient;
    @Mock
    private PlanAgentLimitService planAgentLimitService;

    private MemberService service;

    @BeforeEach
    void setUp() {
        RoleDefaults roleDefaults = new RoleDefaults();
        MemberAccessService access = new MemberAccessService(memberRepository, new AuthorizationService(roleDefaults));
        service = new MemberService(
                memberRepository,
                redisTemplate,
                identityClient,
                roleDefaults,
                access,
                memberCacheEvictor,
                conversationClient,
                planAgentLimitService);
        when(memberRepository.save(any(TenantMember.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    private TenantMember buildMember(String id, String userId, String firstName, MembershipRole role, MembershipStatus status) {
        TenantMember m = TenantMember.builder()
                .id(id)
                .tenantId(TENANT_ID)
                .userId(userId)
                .role(role)
                .status(status)
                .seatType(SeatType.FULL_SEAT)
                .joinedAt(LocalDateTime.now())
                .build();
        when(memberRepository.findById(id)).thenReturn(Optional.of(m));
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, userId)).thenReturn(Optional.of(m));
        when(identityClient.findUserById(userId)).thenReturn(UserResponse.builder()
                .id(userId)
                .firstName(firstName)
                .lastName("Tester")
                .email(firstName.toLowerCase() + "@example.com")
                .build());
        return m;
    }

    @Test
    void memberDetailPreservesStatusAndReturnsPermissionsOnlyForActiveMembership() {
        buildMember("m-1", "u-1", "Zoe", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        buildMember("m-2", "u-2", "An", MembershipRole.OWNER, MembershipStatus.SUSPENDED);

        var active = service.getMemberByTenantIdAndUserId(TENANT_ID, "u-1");
        var suspended = service.getMemberByTenantIdAndUserId(TENANT_ID, "u-2");

        assertThat(active.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(active.getEffectivePermissions()).containsEntry("settings", Map.of("access", "ALL"));
        assertThat(suspended.getStatus()).isEqualTo(MembershipStatus.SUSPENDED);
        assertThat(suspended.getEffectivePermissions()).isEmpty();
    }

    @Test
    void pagedListingPopulatesTeamsFiltersByInboxAndSortsByName() {
        TenantMember m1 = buildMember("m-1", "u-1", "Zoe", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        TenantMember m2 = buildMember("m-2", "u-2", "An", MembershipRole.AGENT, MembershipStatus.ACTIVE);
        TenantMember m3 = buildMember("m-3", "u-3", "Binh", MembershipRole.AGENT, MembershipStatus.SUSPENDED);
        when(memberRepository.findByTenantId(TENANT_ID)).thenReturn(List.of(m1, m2, m3));

        TeamInboxSummaryDto support = TeamInboxSummaryDto.builder()
                .id("inbox-1")
                .name("Support")
                .archived(false)
                .members(List.of(new TeamInboxSummaryDto.MemberRef("m-2")))
                .build();
        when(conversationClient.getDetailedInboxesByTenant(TENANT_ID)).thenReturn(List.of(support));

        PagedTeammatesResponse page1 = service.getTeammatesByTenantPaged(
                TENANT_ID, null, null, null, null, null, "name", "asc", 1, 2);
        assertThat(page1.getTotal()).isEqualTo(3);
        assertThat(page1.getActiveCount()).isEqualTo(2);
        assertThat(page1.getSuspendedCount()).isEqualTo(1);
        assertThat(page1.getItems()).extracting(TeammateResponse::getName)
                .containsExactly("An Tester", "Binh Tester");
        assertThat(page1.getItems().get(0).getTeams()).containsExactly("Support");

        PagedTeammatesResponse byInbox = service.getTeammatesByTenantPaged(
                TENANT_ID, null, null, null, null, "inbox-1", "name", "asc", 1, 10);
        assertThat(byInbox.getTotal()).isEqualTo(1);
        assertThat(byInbox.getItems().get(0).getId()).isEqualTo("m-2");

        PagedTeammatesResponse noInbox = service.getTeammatesByTenantPaged(
                TENANT_ID, null, null, null, null, "NONE", "name", "asc", 1, 10);
        assertThat(noInbox.getTotal()).isEqualTo(2);
    }

    @Test
    void quickUpdateChangesCopilotAndEnforcesAgentQuotaOnReactivation() {
        buildMember("owner-1", "u-owner", "Owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        TenantMember agent = buildMember("agent-1", "u-agent", "Agent", MembershipRole.AGENT, MembershipStatus.SUSPENDED);

        QuickUpdateTeammateRequest req = new QuickUpdateTeammateRequest();
        req.setStatus(MembershipStatus.ACTIVE);
        req.setCopilotAccess("Off");

        TeammateResponse updated = service.quickUpdateTeammate("agent-1", "u-owner", req);
        assertThat(updated.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(updated.getCopilotAccess()).isEqualTo("Off");
        assertThat(agent.getCustomPermissions()).containsKey("copilot");
        verify(planAgentLimitService).assertCanAddAgent(TENANT_ID);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "u-agent");
    }

    @Test
    void quickUpdateBlocksModifyingOwnerOrSelf() {
        buildMember("owner-1", "u-owner", "Owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        buildMember("owner-2", "u-owner2", "Owner2", MembershipRole.OWNER, MembershipStatus.ACTIVE);

        QuickUpdateTeammateRequest req = new QuickUpdateTeammateRequest();
        req.setStatus(MembershipStatus.SUSPENDED);

        assertThatThrownBy(() -> service.quickUpdateTeammate("owner-1", "u-owner", req))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
        assertThatThrownBy(() -> service.quickUpdateTeammate("owner-2", "u-owner", req))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test
    void suspendedMemberGetsEmptyPermissionsAndIsExcludedFromUserMemberships() {
        TenantMember active = buildMember("m-active", "u-1", "Active", MembershipRole.AGENT, MembershipStatus.ACTIVE);
        TenantMember suspended = buildMember("m-susp", "u-susp", "Suspended", MembershipRole.AGENT, MembershipStatus.SUSPENDED);
        TenantMember suspendedSameUser = TenantMember.builder()
                .id("m-susp-2")
                .tenantId("tenant-2")
                .userId("u-1")
                .role(MembershipRole.AGENT)
                .status(MembershipStatus.SUSPENDED)
                .seatType(SeatType.FULL_SEAT)
                .build();
        when(memberRepository.findByUserId("u-1")).thenReturn(List.of(active, suspendedSameUser));

        String suspendedPerms = service.getMemberPermissionsJson(TENANT_ID, suspended.getUserId());
        assertThat(suspendedPerms).isEqualTo("{}");
        verify(redisTemplate, never()).opsForValue();

        List<TenantMember> activeMemberships = service.getMembershipsByUserId("u-1");
        assertThat(activeMemberships).extracting(TenantMember::getId).containsExactly("m-active");
    }

    @Test
    void syncInboxesAndRemoveMemberEnforceAuthorizationAndEvictCache() {
        buildMember("owner-1", "u-owner", "Owner", MembershipRole.OWNER, MembershipStatus.ACTIVE);
        TenantMember agent = buildMember("agent-1", "u-agent", "Agent", MembershipRole.AGENT, MembershipStatus.ACTIVE);

        when(conversationClient.syncMemberInboxes(eq("agent-1"), any())).thenReturn(List.of("inbox-1"));
        when(conversationClient.getDetailedInboxesByTenant(TENANT_ID)).thenReturn(List.of(
                TeamInboxSummaryDto.builder()
                        .id("inbox-1")
                        .name("Sales")
                        .archived(false)
                        .members(List.of(new TeamInboxSummaryDto.MemberRef("agent-1")))
                        .build()));

        TeammateResponse synced = service.syncMemberInboxes("agent-1", "u-owner", List.of("inbox-1"));
        assertThat(synced.getTeams()).containsExactly("Sales");
        assertThat(synced.getTeamIds()).containsExactly("inbox-1");

        // Owner cannot be removed via removeMember
        assertThatThrownBy(() -> service.removeMember("owner-1", "u-owner"))
                .isInstanceOfSatisfying(AppException.class, e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));

        // Agent can be removed by owner, clearing inboxes and evicting Redis cache
        service.removeMember("agent-1", "u-owner");
        verify(memberRepository).delete(agent);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "u-agent");
    }
}

