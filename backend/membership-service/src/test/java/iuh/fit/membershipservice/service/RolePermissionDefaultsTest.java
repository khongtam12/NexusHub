package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.config.PermissionRegistry;
import iuh.fit.membershipservice.dto.response.ModulePermissionSchemaDto;
import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class RolePermissionDefaultsTest {

    private final AuthorizationService authorizationService = new AuthorizationService();

    private TenantMember member(MembershipRole role) {
        return TenantMember.builder().role(role).build();
    }

    @Test
    void adminManagesSettingsExceptBilling() {
        TenantMember admin = member(MembershipRole.ADMIN);

        assertThat(authorizationService.hasPermission(admin, "settings", "settings:general")).isTrue();
        assertThat(authorizationService.hasPermission(admin, "settings", "settings:teammates")).isTrue();
        assertThat(authorizationService.hasPermission(admin, "settings", "settings:billing")).isFalse();
        assertThat(authorizationService.hasPermission(admin, "settings", "settings:usage_alerts")).isFalse();
        assertThat(authorizationService.hasPermission(admin, "settings", "settings:hard_limits")).isFalse();
    }

    @Test
    void agentKeepsTheExistingDefaults() {
        TenantMember agent = member(MembershipRole.AGENT);

        assertThat(authorizationService.hasPermission(agent, "inbox", "inbox:view_all")).isTrue();
        assertThat(authorizationService.hasPermission(agent, "settings", "settings:general")).isFalse();
    }

    @Test
    void customPermissionsStillWinOverDefaults() {
        TenantMember admin = member(MembershipRole.ADMIN);
        admin.setCustomPermissions(Map.of("settings", Map.of("access", "NONE")));

        assertThat(authorizationService.hasPermission(admin, "settings", "settings:general")).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void adminDefaultsCoverEverySettingsPermissionExceptBilling() {
        ModulePermissionSchemaDto settings = new PermissionRegistry().getAllModuleSchemas().stream()
                .filter(module -> "settings".equals(module.getKey()))
                .findFirst()
                .orElseThrow();
        Map<String, Object> module = (Map<String, Object>) RolePermissionDefaults.forRole(MembershipRole.ADMIN)
                .get("settings");
        List<String> granted = (List<String>) module.get("granted");

        Set<String> excluded = Set.of("settings:billing", "settings:usage_alerts", "settings:hard_limits");
        assertThat(granted).containsExactlyInAnyOrderElementsOf(settings.getPermissions().stream()
                .map(ModulePermissionSchemaDto.PermissionItemDto::getKey)
                .filter(key -> !excluded.contains(key))
                .toList());
    }
}
