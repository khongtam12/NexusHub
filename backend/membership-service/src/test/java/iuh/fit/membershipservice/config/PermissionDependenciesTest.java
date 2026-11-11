package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import iuh.fit.membershipservice.service.AuthorizationService;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class PermissionDependenciesTest {

    private final RoleDefaults roleDefaults = new RoleDefaults();
    private final AuthorizationService authorization = new AuthorizationService(roleDefaults);

    @Test
    void dropsMacroChildPermissionsWithoutParent() {
        TenantMember member = custom(List.of("inbox:create_macros", "inbox:edit_macros", "inbox:personal_macros"));

        assertThat(authorization.hasPermission(member, "inbox", "inbox:create_macros")).isFalse();
        assertThat(authorization.hasPermission(member, "inbox", "inbox:edit_macros")).isFalse();
        assertThat(authorization.hasPermission(member, "inbox", "inbox:personal_macros")).isTrue();
    }

    @Test
    void keepsMacroChildPermissionsWhenParentIsGranted() {
        TenantMember member = custom(List.of("inbox:manage_shared_macros", "inbox:delete_macros"));

        assertThat(authorization.hasPermission(member, "inbox", "inbox:manage_shared_macros")).isTrue();
        assertThat(authorization.hasPermission(member, "inbox", "inbox:delete_macros")).isTrue();
        assertThat(authorization.hasPermission(member, "inbox", "inbox:create_macros")).isFalse();
    }

    @Test
    void fullModuleAccessIsUnaffected() {
        TenantMember admin = TenantMember.builder().role(MembershipRole.ADMIN).build();

        assertThat(authorization.hasPermission(admin, "inbox", "inbox:create_macros")).isTrue();
    }

    @Test
    void doesNotMutateStoredPermissionsAndKeepsOtherModules() {
        List<Object> granted = new ArrayList<>(List.of("inbox:create_macros", "inbox:reply_conversations"));
        Map<String, Object> inbox = new HashMap<>(Map.of("access", "SOME", "granted", granted));
        Map<String, Object> knowledge = Map.of("access", "ALL");
        Map<String, Object> stored = new HashMap<>(Map.of("inbox", inbox, "knowledge", knowledge));

        Map<String, Object> effective = PermissionDependencies.normalize(stored);

        assertThat(granted).containsExactly("inbox:create_macros", "inbox:reply_conversations");
        assertThat(((Map<?, ?>) effective.get("inbox")).get("granted"))
                .isEqualTo(List.of("inbox:reply_conversations"));
        assertThat(effective.get("knowledge")).isSameAs(knowledge);
    }

    @Test
    void returnsSameInstanceWhenNothingChanges() {
        Map<String, Object> perms = Map.of("inbox", Map.of("access", "SOME", "granted", List.of("inbox:reply_conversations")));

        assertThat(PermissionDependencies.normalize(perms)).isSameAs(perms);
        assertThat(PermissionDependencies.normalize(null)).isNull();
    }

    @Test
    void allDeclaredParentsAndChildrenExistInRegistry() {
        List<String> registryKeys = new PermissionRegistry().getAllModuleSchemas().stream()
                .filter(module -> module.getPermissions() != null)
                .flatMap(module -> module.getPermissions().stream())
                .map(item -> item.getKey())
                .toList();

        PermissionDependencies.CHILD_TO_PARENT.forEach((child, parent) -> {
            assertThat(registryKeys).contains(child, parent);
        });
    }

    private static TenantMember custom(List<String> inboxGranted) {
        return TenantMember.builder()
                .role(MembershipRole.CUSTOM)
                .customPermissions(Map.of("inbox", Map.of("access", "SOME", "granted", inboxGranted)))
                .build();
    }
}
