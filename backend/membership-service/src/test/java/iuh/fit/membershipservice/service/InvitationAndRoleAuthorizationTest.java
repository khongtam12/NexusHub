package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.dto.request.CreateCustomRoleRequest;
import iuh.fit.membershipservice.dto.request.InvitationRequest;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.mapper.TenantInvitationMapper;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantCustomRole;
import iuh.fit.membershipservice.model.TenantInvitation;
import iuh.fit.membershipservice.model.TenantInvitationStatus;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.InvitationRepository;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InvitationAndRoleAuthorizationTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String CALLER = "caller";

    @Mock
    private InvitationRepository invitationRepository;
    @Mock
    private RabbitTemplate rabbitTemplate;
    @Mock
    private IdentityClient identityClient;
    @Mock
    private MemberRepository memberRepository;
    @Mock
    private ConversationClient conversationClient;
    @Mock
    private TenantInvitationMapper tenantInvitationMapper;
    @Mock
    private TenantCustomRoleRepository tenantCustomRoleRepository;
    @Spy
    private MemberAccessService memberAccessService =
            new MemberAccessService(null, new AuthorizationService(new RoleDefaults()));
    @Mock
    private PlanAgentLimitService planAgentLimitService;

    @InjectMocks
    private InvitationService invitationService;

    private CustomRoleService customRoleService;

    private final TenantMember admin = TenantMember.builder().id("m1").role(MembershipRole.ADMIN).build();

    @BeforeEach
    void setUp() {
        customRoleService = new CustomRoleService(tenantCustomRoleRepository, memberAccessService, memberRepository,
                mock(MemberCacheEvictor.class));
        doReturn(admin).when(memberAccessService).requireTeamManager(TENANT_ID, CALLER);
    }

    private void callerIsDenied() {
        doThrow(new AppException(ErrorCode.UNAUTHORIZED))
                .when(memberAccessService).requireTeamManager(TENANT_ID, CALLER);
    }

    private InvitationRequest invite(MembershipRole role) {
        InvitationRequest request = new InvitationRequest();
        request.setTenantId(TENANT_ID);
        request.setEmail("new@example.test");
        request.setRole(role);
        request.setInvitedBy("spoofed");
        return request;
    }

    private TenantInvitation pendingInvitation() {
        TenantInvitation invitation = new TenantInvitation();
        invitation.setTenantId(TENANT_ID);
        invitation.setEmail("new@example.test");
        invitation.setStatus(TenantInvitationStatus.PENDING);
        when(invitationRepository.findById("invitation-1")).thenReturn(Optional.of(invitation));
        return invitation;
    }

    private void assertFails(ThrowingAction action, ErrorCode code) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(code));
    }

    private interface ThrowingAction {
        void run() throws Exception;
    }

    @Test
    void outsiderCannotInvite() {
        callerIsDenied();

        assertFails(() -> invitationService.sendInvitation(invite(MembershipRole.AGENT), CALLER), ErrorCode.UNAUTHORIZED);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void ownerCannotBeInvited() {
        assertFails(() -> invitationService.sendInvitation(invite(MembershipRole.OWNER), CALLER),
                ErrorCode.OWNER_ROLE_NOT_ASSIGNABLE);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void inviterIsTakenFromTheCaller() throws Exception {
        invitationService.sendInvitation(invite(MembershipRole.AGENT), CALLER);

        ArgumentCaptor<TenantInvitation> saved = ArgumentCaptor.forClass(TenantInvitation.class);
        verify(invitationRepository).save(saved.capture());
        assertThat(saved.getValue().getInvitedBy()).isEqualTo(CALLER);
    }

    @Test
    void customRoleOfAnotherTenantIsRejected() {
        InvitationRequest request = invite(MembershipRole.CUSTOM);
        request.setCustomRoleId("role-1");
        when(tenantCustomRoleRepository.findById("role-1"))
                .thenReturn(Optional.of(TenantCustomRole.builder().tenantId("other-tenant").build()));

        assertFails(() -> invitationService.sendInvitation(request, CALLER), ErrorCode.ROLE_NOT_FOUND);
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void outsiderCannotListResendOrRevoke() {
        callerIsDenied();
        pendingInvitation();

        assertFails(() -> invitationService.getPendingInvitationsByTenantId(TENANT_ID, CALLER), ErrorCode.UNAUTHORIZED);
        assertFails(() -> invitationService.resendInvitation("invitation-1", CALLER), ErrorCode.UNAUTHORIZED);
        assertFails(() -> invitationService.revokeInvitation("invitation-1", CALLER), ErrorCode.UNAUTHORIZED);
        verify(invitationRepository, never()).delete(any());
        verify(invitationRepository, never()).save(any());
    }

    @Test
    void managerCanRevoke() {
        TenantInvitation invitation = pendingInvitation();

        invitationService.revokeInvitation("invitation-1", CALLER);

        verify(invitationRepository).delete(invitation);
    }

    @Test
    void outsiderCannotCreateOrDeleteRoles() {
        callerIsDenied();
        when(tenantCustomRoleRepository.findById("role-1"))
                .thenReturn(Optional.of(TenantCustomRole.builder().tenantId(TENANT_ID).build()));

        assertFails(() -> customRoleService.createCustomRole(TENANT_ID, CALLER, new CreateCustomRoleRequest()),
                ErrorCode.UNAUTHORIZED);
        assertFails(() -> customRoleService.deleteCustomRole("role-1", CALLER), ErrorCode.UNAUTHORIZED);
        verify(tenantCustomRoleRepository, never()).save(any());
    }

    @Test
    void pendingListStillWorksForManagers() {
        when(invitationRepository.findByTenantIdAndStatus(TENANT_ID, TenantInvitationStatus.PENDING))
                .thenReturn(List.of());

        assertThat(invitationService.getPendingInvitationsByTenantId(TENANT_ID, CALLER)).isEmpty();
    }
}
