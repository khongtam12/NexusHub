package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.client.ConversationClient;
import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.dto.request.BulkInvitationRequest;
import iuh.fit.membershipservice.dto.response.BulkInvitationResponse;
import iuh.fit.membershipservice.dto.response.TenantInvitationResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.mapper.TenantInvitationMapper;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantInvitation;
import iuh.fit.membershipservice.model.TenantInvitationStatus;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.InvitationRepository;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.repository.TenantCustomRoleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class InvitationBulkAndListTest {

    private static final String TENANT_ID = "tenant-1";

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
    private TenantInvitationMapper mapper;
    @Mock
    private TenantCustomRoleRepository customRoleRepository;
    @Mock
    private PlanAgentLimitService planAgentLimitService;

    private InvitationService service;

    @BeforeEach
    void setUp() {
        RoleDefaults roleDefaults = new RoleDefaults();
        MemberAccessService access = new MemberAccessService(memberRepository, new AuthorizationService(roleDefaults));
        service = new InvitationService(
                invitationRepository,
                rabbitTemplate,
                identityClient,
                memberRepository,
                conversationClient,
                mapper,
                customRoleRepository,
                access,
                planAgentLimitService);

        TenantMember owner = TenantMember.builder()
                .id("m-owner")
                .tenantId(TENANT_ID)
                .userId("u-owner")
                .role(MembershipRole.OWNER)
                .status(MembershipStatus.ACTIVE)
                .seatType(SeatType.FULL_SEAT)
                .build();
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, "u-owner")).thenReturn(Optional.of(owner));
        when(memberRepository.findByTenantId(TENANT_ID)).thenReturn(List.of(owner));
        when(identityClient.findUserById("u-owner")).thenReturn(UserResponse.builder()
                .id("u-owner")
                .firstName("Tam")
                .lastName("Khong")
                .email("owner@example.com")
                .build());
        when(invitationRepository.save(any(TenantInvitation.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    void bulkInviteSkipsDuplicatesValidatesRowsAndReturnsLinks() throws Exception {
        when(invitationRepository.findByTenantIdAndStatus(TENANT_ID, TenantInvitationStatus.PENDING))
                .thenReturn(List.of());

        BulkInvitationRequest req = BulkInvitationRequest.builder()
                .tenantId(TENANT_ID)
                .items(List.of(
                        BulkInvitationRequest.BulkInvitationItem.builder()
                                .email("new1@example.com").name("New One").role(MembershipRole.AGENT).seatType(SeatType.FULL_SEAT).build(),
                        BulkInvitationRequest.BulkInvitationItem.builder()
                                .email("owner@example.com").role(MembershipRole.AGENT).build(),
                        BulkInvitationRequest.BulkInvitationItem.builder()
                                .email("new1@example.com").role(MembershipRole.AGENT).build(),
                        BulkInvitationRequest.BulkInvitationItem.builder()
                                .email("bad-email").role(MembershipRole.AGENT).build(),
                        BulkInvitationRequest.BulkInvitationItem.builder()
                                .email("boss@example.com").role(MembershipRole.OWNER).build()
                ))
                .build();

        BulkInvitationResponse resp = service.bulkSendInvitations(req, "u-owner");
        assertThat(resp.getSentCount()).isEqualTo(1);
        assertThat(resp.getSentInvites()).hasSize(1);
        assertThat(resp.getSentInvites().get(0).getInviteLink()).contains("token=");
        assertThat(resp.getSkippedDuplicates()).containsExactly("owner@example.com", "new1@example.com");
        assertThat(resp.getErrors()).hasSize(2);
    }

    @Test
    void pendingInvitationsResolvesInviterNameAndFiltersExpired() {
        TenantInvitation active = new TenantInvitation();
        active.setId("inv-1");
        active.setTenantId(TENANT_ID);
        active.setEmail("active@example.com");
        active.setInvitedBy("u-owner");
        active.setStatus(TenantInvitationStatus.PENDING);
        active.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).plusHours(12));

        TenantInvitation expired = new TenantInvitation();
        expired.setId("inv-2");
        expired.setTenantId(TENANT_ID);
        expired.setEmail("expired@example.com");
        expired.setInvitedBy("u-owner");
        expired.setStatus(TenantInvitationStatus.PENDING);
        expired.setExpiresAt(LocalDateTime.now(ZoneOffset.UTC).minusHours(2));

        when(invitationRepository.findByTenantIdAndStatus(TENANT_ID, TenantInvitationStatus.PENDING))
                .thenReturn(List.of(active, expired));
        when(mapper.toTenantInvitationResponse(any(TenantInvitation.class))).thenAnswer(inv -> {
            TenantInvitation src = inv.getArgument(0);
            return TenantInvitationResponse.builder()
                    .id(src.getId())
                    .tenantId(src.getTenantId())
                    .email(src.getEmail())
                    .invitedBy(src.getInvitedBy())
                    .expiresAt(src.getExpiresAt())
                    .status(src.getStatus())
                    .build();
        });

        List<TenantInvitationResponse> expiredOnly = service.getPendingInvitationsByTenantId(
                TENANT_ID, "u-owner", null, "EXPIRED");
        assertThat(expiredOnly).hasSize(1);
        assertThat(expiredOnly.get(0).getEmail()).isEqualTo("expired@example.com");
        assertThat(expiredOnly.get(0).isExpired()).isTrue();
        assertThat(expiredOnly.get(0).getInvitedByName()).isEqualTo("Tam Khong");
    }
}

