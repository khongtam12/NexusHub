package iuh.fit.membershipservice;

import iuh.fit.membershipservice.config.RoleDefaults;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.service.AuthorizationService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class AuthorizationServiceTest {

    private final RoleDefaults defaults = new RoleDefaults();
    private final AuthorizationService authorization = new AuthorizationService(defaults);

    @Test
    void ownerBypassesEveryPermission() {
        TenantMember owner = TenantMember.builder().role(MembershipRole.OWNER).build();
        assertThat(authorization.hasPermission(owner, "unknown", "unknown:action")).isTrue();
    }

    @Test
    void adminCannotUseBillingButCanManageTeammates() {
        TenantMember admin = TenantMember.builder().role(MembershipRole.ADMIN).build();
        assertThat(authorization.hasPermission(admin, "settings", "settings:billing")).isFalse();
        assertThat(authorization.hasPermission(admin, "settings", "settings:teammates")).isTrue();
    }

    @Test
    void agentUsesLeastPrivilegeDefaults() {
        TenantMember agent = TenantMember.builder().role(MembershipRole.AGENT).build();
        assertThat(authorization.hasPermission(agent, "knowledge", "knowledge:draft_articles")).isTrue();
        assertThat(authorization.hasPermission(agent, "knowledge", "knowledge:publish_articles")).isFalse();
        assertThat(authorization.hasPermission(agent, "automation", "automation:view_settings")).isFalse();
        assertThat(authorization.hasPermission(agent, "missing", "missing:action")).isFalse();
    }

    @Test
    void explicitMemberOverrideWinsOverRoleDefault() {
        TenantMember agent = TenantMember.builder()
                .role(MembershipRole.AGENT)
                .customPermissions(Map.of(
                        "knowledge", Map.of("access", "SOME", "granted", List.of("knowledge:publish_articles"))))
                .build();
        assertThat(authorization.hasPermission(agent, "knowledge", "knowledge:publish_articles")).isTrue();
        assertThat(authorization.hasPermission(agent, "knowledge", "knowledge:draft_articles")).isFalse();
    }
}
