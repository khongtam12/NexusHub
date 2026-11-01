package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.exception.AppException;
import iuh.fit.membershipservice.exception.ErrorCode;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.MembershipStatus;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.repository.MemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class MemberAccessServiceTest {

    private static final String TENANT_ID = "tenant-1";
    private static final String USER_ID = "user-1";

    @Mock
    private MemberRepository memberRepository;

    private MemberAccessService service;

    @BeforeEach
    void setUp() {
        service = new MemberAccessService(memberRepository, new AuthorizationService(new RoleDefaults()));
    }

    private TenantMember member(MembershipRole role, MembershipStatus status, Map<String, Object> permissions) {
        TenantMember member = TenantMember.builder()
                .id("member-1")
                .tenantId(TENANT_ID)
                .userId(USER_ID)
                .role(role)
                .status(status)
                .customPermissions(permissions)
                .build();
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, USER_ID)).thenReturn(Optional.of(member));
        return member;
    }

    private void assertDenied(Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
    }

    @Test
    void nonMemberIsDenied() {
        when(memberRepository.findByTenantIdAndUserId(TENANT_ID, USER_ID)).thenReturn(Optional.empty());

        assertDenied(() -> service.requireActiveMember(TENANT_ID, USER_ID));
    }

    @Test
    void missingIdentityIsDenied() {
        assertDenied(() -> service.requireActiveMember(TENANT_ID, null));
        assertDenied(() -> service.requireActiveMember(TENANT_ID, " "));
        assertDenied(() -> service.requireActiveMember(null, USER_ID));
    }

    @Test
    void suspendedMemberIsDenied() {
        member(MembershipRole.OWNER, MembershipStatus.SUSPENDED, null);

        assertDenied(() -> service.requireTeamManager(TENANT_ID, USER_ID));
    }

    @ParameterizedTest
    @EnumSource(value = MembershipRole.class, names = {"OWNER", "ADMIN"})
    void ownerAndAdminManageTheTeam(MembershipRole role) {
        member(role, MembershipStatus.ACTIVE, null);

        assertThatCode(() -> service.requireTeamManager(TENANT_ID, USER_ID)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @EnumSource(value = MembershipRole.class, names = {"AGENT", "MEMBER", "CUSTOM"})
    void otherRolesCannotManageTheTeamByDefault(MembershipRole role) {
        member(role, MembershipStatus.ACTIVE, null);

        assertDenied(() -> service.requireTeamManager(TENANT_ID, USER_ID));
    }

    @Test
    void grantedPermissionAllowsManagingTheTeam() {
        member(MembershipRole.CUSTOM, MembershipStatus.ACTIVE,
                Map.of("settings", Map.of("access", "CUSTOM", "granted", List.of("settings:teammates"))));

        assertThatCode(() -> service.requireTeamManager(TENANT_ID, USER_ID)).doesNotThrowAnyException();
    }

    @Test
    void anotherSettingsPermissionDoesNotAllowManagingTheTeam() {
        member(MembershipRole.CUSTOM, MembershipStatus.ACTIVE,
                Map.of("settings", Map.of("access", "SOME", "granted", List.of("settings:general"))));

        assertDenied(() -> service.requireTeamManager(TENANT_ID, USER_ID));
    }

    @Test
    void turnedOffModuleDeniesEvenWithGrantedList() {
        member(MembershipRole.CUSTOM, MembershipStatus.ACTIVE,
                Map.of("settings", Map.of("access", "NONE", "granted", List.of("settings:teammates"))));

        assertDenied(() -> service.requireTeamManager(TENANT_ID, USER_ID));
    }

    @Test
    void ownerRoleCannotBeAssignedByAnyone() {
        TenantMember owner = member(MembershipRole.OWNER, MembershipStatus.ACTIVE, null);

        assertThatThrownBy(() -> service.requireAssignableRole(owner, MembershipRole.OWNER))
                .isInstanceOfSatisfying(AppException.class, exception ->
                        assertThat(exception.getErrorCode()).isEqualTo(ErrorCode.OWNER_ROLE_NOT_ASSIGNABLE));
    }

    @Test
    void adminRoleRequiresAnAdminCaller() {
        TenantMember custom = member(MembershipRole.CUSTOM, MembershipStatus.ACTIVE, null);
        TenantMember admin = member(MembershipRole.ADMIN, MembershipStatus.ACTIVE, null);

        assertDenied(() -> service.requireAssignableRole(custom, MembershipRole.ADMIN));
        assertThatCode(() -> service.requireAssignableRole(admin, MembershipRole.ADMIN)).doesNotThrowAnyException();
        assertThatCode(() -> service.requireAssignableRole(custom, MembershipRole.AGENT)).doesNotThrowAnyException();
        assertThatCode(() -> service.requireAssignableRole(custom, null)).doesNotThrowAnyException();
    }
}
