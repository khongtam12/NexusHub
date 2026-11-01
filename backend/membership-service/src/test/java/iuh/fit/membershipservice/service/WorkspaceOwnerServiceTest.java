package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.response.OwnerEventResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.OwnerEventAction;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.model.WorkspaceOwnerEvent;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.WorkspaceOwnerEventRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class WorkspaceOwnerServiceTest {

    private static final String TENANT_ID = "tenant-1";

    @Mock
    private MemberRepository memberRepository;
    @Mock
    private WorkspaceOwnerEventRepository eventRepository;
    @Mock
    private MemberCacheEvictor memberCacheEvictor;
    @Mock
    private WorkspaceOwnerNotifier notifier;
    @Mock
    private IdentityClient identityClient;

    private WorkspaceOwnerService service;
    private final List<TenantMember> owners = new ArrayList<>();

    @BeforeEach
    void setUp() {
        MemberAccessService access = new MemberAccessService(memberRepository, new AuthorizationService(new RoleDefaults()));
        service = new WorkspaceOwnerService(memberRepository, eventRepository, access, memberCacheEvictor, notifier,
                identityClient);
        when(memberRepository.lockOwners(TENANT_ID)).thenReturn(owners);
        when(identityClient.findUserById(any())).thenAnswer(invocation -> UserResponse.builder()
                .id(invocation.getArgument(0))
                .firstName("User")
                .lastName(invocation.getArgument(0))
                .email(invocation.getArgument(0) + "@example.test")
                .status("ACTIVE")
                .build());
    }

    private TenantMember member(String name, MembershipRole role, MembershipStatus status) {
        TenantMember member = TenantMember.builder()
                .id(name)
                .tenantId(TENANT_ID)
                .userId("user-" + name)
                .role(role)
                .status(status)
                .seatType(SeatType.FULL_SEAT)
                .customPermissions(Map.of("inbox", Map.of("access", "ALL")))
                .build();
        when(memberRepository.findById(name)).thenReturn(Optional.of(member));
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, "user-" + name)).thenReturn(Optional.of(member));
        if (role == MembershipRole.OWNER) {
            owners.add(member);
        }
        return member;
    }

    private TenantMember active(String name, MembershipRole role) {
        return member(name, role, MembershipStatus.ACTIVE);
    }

    private void assertFails(Runnable action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(code));
        verify(memberRepository, never()).save(any());
        verify(eventRepository, never()).save(any());
    }

    private WorkspaceOwnerEvent savedEvent() {
        ArgumentCaptor<WorkspaceOwnerEvent> event = ArgumentCaptor.forClass(WorkspaceOwnerEvent.class);
        verify(eventRepository).save(event.capture());
        return event.getValue();
    }

    @Test
    void ownerAddsATeammateAsOwner() {
        active("owner", MembershipRole.OWNER);
        TenantMember agent = active("agent", MembershipRole.AGENT);

        service.addOwner(TENANT_ID, "user-owner", "agent");

        assertThat(agent.getRole()).isEqualTo(MembershipRole.OWNER);
        WorkspaceOwnerEvent event = savedEvent();
        assertThat(event.getAction()).isEqualTo(OwnerEventAction.PROMOTED);
        assertThat(event.getActorUserId()).isEqualTo("user-owner");
        assertThat(event.getTargetUserId()).isEqualTo("user-agent");
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-agent");
        verify(notifier).notifyAfterCommit(eq(TENANT_ID), eq("user-owner"), eq("user-agent"),
                eq(OwnerEventAction.PROMOTED), eq(List.of("user-owner")));
    }

    @Test
    void adminCannotAddOwners() {
        active("owner", MembershipRole.OWNER);
        active("admin", MembershipRole.ADMIN);
        active("agent", MembershipRole.AGENT);

        assertFails(() -> service.addOwner(TENANT_ID, "user-admin", "agent"), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void outsiderCannotAddOwners() {
        active("owner", MembershipRole.OWNER);
        active("agent", MembershipRole.AGENT);
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, "outsider")).thenReturn(Optional.empty());

        assertFails(() -> service.addOwner(TENANT_ID, "outsider", "agent"), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void suspendedOwnerCannotAct() {
        member("owner", MembershipRole.OWNER, MembershipStatus.SUSPENDED);
        active("agent", MembershipRole.AGENT);

        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "agent"), ErrorCode.UNAUTHORIZED);
    }

    @Test
    void memberOfAnotherWorkspaceCannotBeAdded() {
        active("owner", MembershipRole.OWNER);
        when(memberRepository.findById("foreign")).thenReturn(Optional.of(
                TenantMember.builder().id("foreign").tenantId("other").role(MembershipRole.AGENT).build()));

        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "foreign"), ErrorCode.MEMBER_NOT_EXISTED);
    }

    @Test
    void existingOwnerCannotBeAddedAgain() {
        active("owner", MembershipRole.OWNER);
        active("second", MembershipRole.OWNER);

        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "second"), ErrorCode.ALREADY_OWNER);
    }

    @Test
    void suspendedOrLiteMembersAreNotEligible() {
        active("owner", MembershipRole.OWNER);
        member("suspended", MembershipRole.AGENT, MembershipStatus.SUSPENDED);
        active("lite", MembershipRole.AGENT).setSeatType(SeatType.LITE_SEAT);

        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "suspended"), ErrorCode.MEMBER_NOT_ELIGIBLE);
        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "lite"), ErrorCode.MEMBER_NOT_ELIGIBLE);
    }

    @Test
    void suspendedAccountIsNotEligible() {
        active("owner", MembershipRole.OWNER);
        active("agent", MembershipRole.AGENT);
        when(identityClient.findUserById("user-agent"))
                .thenReturn(UserResponse.builder().status("SUSPENDED").build());

        assertFails(() -> service.addOwner(TENANT_ID, "user-owner", "agent"), ErrorCode.MEMBER_NOT_ELIGIBLE);
    }

    @Test
    void lastOwnerCannotStepDown() {
        active("owner", MembershipRole.OWNER);

        assertFails(() -> service.removeOwner(TENANT_ID, "user-owner", "owner"), ErrorCode.LAST_OWNER);
    }

    @Test
    void suspendedOwnerDoesNotCountAsARemainingOwner() {
        active("owner", MembershipRole.OWNER);
        member("suspended", MembershipRole.OWNER, MembershipStatus.SUSPENDED);

        assertFails(() -> service.removeOwner(TENANT_ID, "user-owner", "owner"), ErrorCode.LAST_OWNER);
    }

    @Test
    void ownerRemovesAnotherOwnerWhoBecomesAdminWithDefaultPermissions() {
        active("owner", MembershipRole.OWNER);
        TenantMember second = active("second", MembershipRole.OWNER);

        service.removeOwner(TENANT_ID, "user-owner", "second");

        assertThat(second.getRole()).isEqualTo(MembershipRole.ADMIN);
        assertThat(second.getCustomPermissions()).isNull();
        assertThat(savedEvent().getAction()).isEqualTo(OwnerEventAction.REMOVED);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-second");
    }

    @Test
    void ownerStepsDownWhenAnotherOwnerRemains() {
        TenantMember owner = active("owner", MembershipRole.OWNER);
        active("second", MembershipRole.OWNER);

        service.removeOwner(TENANT_ID, "user-owner", "owner");

        assertThat(owner.getRole()).isEqualTo(MembershipRole.ADMIN);
    }

    @Test
    void suspendedOwnerCanBeRemoved() {
        active("owner", MembershipRole.OWNER);
        TenantMember suspended = member("suspended", MembershipRole.OWNER, MembershipStatus.SUSPENDED);

        service.removeOwner(TENANT_ID, "user-owner", "suspended");

        assertThat(suspended.getRole()).isEqualTo(MembershipRole.ADMIN);
    }

    @Test
    void removingSomeoneWhoIsNotAnOwnerFails() {
        active("owner", MembershipRole.OWNER);
        active("second", MembershipRole.OWNER);
        active("agent", MembershipRole.AGENT);

        assertFails(() -> service.removeOwner(TENANT_ID, "user-owner", "agent"), ErrorCode.NOT_AN_OWNER);
    }

    @Test
    void transferSwapsRolesAndClearsBothCaches() {
        TenantMember owner = active("owner", MembershipRole.OWNER);
        TenantMember agent = active("agent", MembershipRole.AGENT);

        service.transferOwnership(TENANT_ID, "user-owner", "agent");

        assertThat(agent.getRole()).isEqualTo(MembershipRole.OWNER);
        assertThat(owner.getRole()).isEqualTo(MembershipRole.ADMIN);
        assertThat(savedEvent().getAction()).isEqualTo(OwnerEventAction.TRANSFERRED);
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-owner");
        verify(memberCacheEvictor).evictAfterCommit(TENANT_ID, "user-agent");
    }

    @Test
    void transferToSelfFails() {
        active("owner", MembershipRole.OWNER);

        assertFails(() -> service.transferOwnership(TENANT_ID, "user-owner", "owner"), ErrorCode.ALREADY_OWNER);
    }

    @Test
    void anyMemberCanListOwners() {
        active("owner", MembershipRole.OWNER);
        active("agent", MembershipRole.AGENT);
        when(memberRepository.findByTenantIdAndRole(TENANT_ID, MembershipRole.OWNER)).thenReturn(owners);

        assertThat(service.listOwners(TENANT_ID, "user-agent"))
                .singleElement()
                .satisfies(owner -> {
                    assertThat(owner.name()).isEqualTo("User user-owner");
                    assertThat(owner.email()).isEqualTo("user-owner@example.test");
                });
    }

    @Test
    void onlyOwnersSeeHistory() {
        active("owner", MembershipRole.OWNER);
        active("agent", MembershipRole.AGENT);
        when(eventRepository.findTop50ByTenantIdOrderByCreatedAtDesc(TENANT_ID)).thenReturn(List.of(
                WorkspaceOwnerEvent.builder().id("e1").tenantId(TENANT_ID).actorUserId("user-owner")
                        .targetUserId("user-agent").action(OwnerEventAction.PROMOTED).build()));

        assertThatThrownBy(() -> service.listHistory(TENANT_ID, "user-agent")).isInstanceOf(AppException.class);

        List<OwnerEventResponse> history = service.listHistory(TENANT_ID, "user-owner");
        assertThat(history).singleElement().satisfies(event -> {
            assertThat(event.actorName()).isEqualTo("User user-owner");
            assertThat(event.targetName()).isEqualTo("User user-agent");
        });
    }
}
