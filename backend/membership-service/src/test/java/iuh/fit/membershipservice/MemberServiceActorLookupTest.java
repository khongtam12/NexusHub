package iuh.fit.membershipservice;

import iuh.fit.membershipservice.client.IdentityClient;
import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.dto.response.TeammateResponse;
import iuh.fit.membershipservice.dto.response.UserResponse;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import iuh.fit.membershipservice.service.MemberAccessService;
import iuh.fit.membershipservice.service.MemberCacheEvictor;
import iuh.fit.membershipservice.service.MemberService;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class MemberServiceActorLookupTest {

    @Test
    void resolvesOnlyRequestedAuditActorsBeforeCallingIdentityService() {
        MemberRepository repository = mock(MemberRepository.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        IdentityClient identity = mock(IdentityClient.class);
        RoleDefaults roleDefaults = mock(RoleDefaults.class);
        MemberService service = new MemberService(repository, redis, identity, roleDefaults, mock(MemberAccessService.class),
                mock(MemberCacheEvictor.class));

        TenantMember requested = member("agent-1", "user-1");
        TenantMember unrelated = member("agent-2", "user-2");
        when(repository.findByTenantId("tenant-1")).thenReturn(List.of(requested, unrelated));
        when(identity.findUserById("user-1")).thenReturn(UserResponse.builder()
                .id("user-1")
                .firstName("An")
                .lastName("Nguyen")
                .email("an@example.com")
                .avatarUrl("https://cdn.example.com/an.png")
                .build());

        List<TeammateResponse> result = service.getTeammatesByTenant(
                "tenant-1", null, null, null, null, null, 10, Set.of("agent-1"));

        assertThat(result).hasSize(1);
        assertThat(result.getFirst().getName()).isEqualTo("An Nguyen");
        assertThat(result.getFirst().getAvatarUrl()).isEqualTo("https://cdn.example.com/an.png");
        verify(identity).findUserById("user-1");
        verify(identity, never()).findUserById("user-2");
    }

    private TenantMember member(String memberId, String userId) {
        return TenantMember.builder()
                .id(memberId)
                .tenantId("tenant-1")
                .userId(userId)
                .role(MembershipRole.AGENT)
                .status(MembershipStatus.ACTIVE)
                .seatType(SeatType.FULL_SEAT)
                .joinedAt(LocalDateTime.now())
                .build();
    }
}
