package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Nguồn duy nhất cho quyền mặc định của Owner / Admin / Agent.
 * Định dạng trùng với JSON lưu ở tenant_custom_role.permissions:
 * { module: { access: ALL | SOME | NONE | OFF, granted: [..] } }.
 * Module không được cấp phải ghi NONE tường minh.
 */
@Component
public class RoleDefaults {

    private static final String ALL = "ALL";
    private static final String SOME = "SOME";
    private static final String NONE = "NONE";

    private static final List<String> ALL_MODULES = List.of(
            "copilot", "inbox", "reports", "settings", "data_security",
            "apps_integrations", "knowledge", "automation", "operator", "outbound");

    private static final List<String> ADMIN_SETTINGS_GRANTED = List.of(
            "settings:general", "settings:teammates", "settings:profile_own",
            "settings:profile_others", "settings:teams", "settings:status",
            "settings:messenger", "settings:proactive_support", "settings:sender_domain");

    private final Map<String, Object> owner = buildOwner();
    private final Map<String, Object> admin = buildAdmin();
    private final Map<String, Object> agent = buildAgent();

    public Map<String, Object> ownerPermissions() {
        return owner;
    }

    public Map<String, Object> adminPermissions() {
        return admin;
    }

    public Map<String, Object> agentPermissions() {
        return agent;
    }

    public Map<String, Object> defaultsFor(MembershipRole role) {
        if (role == MembershipRole.OWNER) {
            return owner;
        }
        if (role == MembershipRole.ADMIN) {
            return admin;
        }
        return agent;
    }

    /**
     * Thứ tự ưu tiên: Owner (toàn quyền) -> customPermissions của member
     * -> quyền của customRole -> mặc định theo role.
     */
    public Map<String, Object> resolve(TenantMember member) {
        if (member == null) {
            return Map.of();
        }
        if (member.getRole() == MembershipRole.OWNER) {
            return owner;
        }
        Map<String, Object> perms = member.getCustomPermissions();
        if ((perms == null || perms.isEmpty()) && member.getCustomRole() != null) {
            perms = member.getCustomRole().getPermissions();
        }
        if (perms == null || perms.isEmpty()) {
            perms = defaultsFor(member.getRole());
        }
        return PermissionDependencies.normalize(perms);
    }

    private static Map<String, Object> module(String access) {
        return Map.of("access", access);
    }

    private static Map<String, Object> some(List<String> granted) {
        return Map.of("access", SOME, "granted", granted);
    }

    private static Map<String, Object> buildOwner() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversation_access", module("ALL_CONVERSATIONS"));
        ALL_MODULES.forEach(key -> result.put(key, module(ALL)));
        return Map.copyOf(result);
    }

    private static Map<String, Object> buildAdmin() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversation_access", module("ALL_CONVERSATIONS"));
        ALL_MODULES.forEach(key -> result.put(key, module(ALL)));
        // Admin không có billing / usage_alerts / hard_limits
        result.put("settings", some(ADMIN_SETTINGS_GRANTED));
        return Map.copyOf(result);
    }

    private static Map<String, Object> buildAgent() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversation_access", module("ASSIGNED_TO_THEIR_TEAMS_ONLY"));
        result.put("copilot", module(ALL));
        result.put("inbox", some(List.of(
                "inbox:view_assigned_to_me", "inbox:view_team_inboxes",
                "inbox:view_service_queue", "inbox:create_conv",
                "inbox:reply_conversations", "inbox:edit_notes", "inbox:personal_macros")));
        result.put("knowledge", some(List.of(
                "knowledge:manage_content", "knowledge:draft_articles")));
        result.put("data_security", some(List.of(
                "data:access_lists", "data:profiles", "data:team_details")));
        result.put("settings", some(List.of(
                "settings:profile_own", "settings:status")));
        List.of("reports", "automation", "outbound", "apps_integrations", "operator")
                .forEach(key -> result.put(key, module(NONE)));
        return Map.copyOf(result);
    }
}
