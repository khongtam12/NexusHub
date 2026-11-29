package iuh.fit.membershipservice.config;

import iuh.fit.membershipservice.model.MembershipRole;
import iuh.fit.membershipservice.model.SeatType;
import iuh.fit.membershipservice.model.TenantMember;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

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
            "knowledge", "automation", "outbound");

    private static final List<String> ADMIN_SETTINGS_GRANTED = List.of(
            "settings:general", "settings:teammates", "settings:profile_own",
            "settings:teams", "settings:status", "settings:messenger");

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
        Map<String, Object> resolved = PermissionDependencies.normalize(perms);
        if (member.getSeatType() == SeatType.LITE_SEAT) {
            return enforceLiteSeat(resolved);
        }
        return resolved;
    }

    /**
     * Ép giới hạn quyền hiệu lực cho LITE_SEAT: Copilot luôn OFF và mọi module
     * chỉ được giữ lại các quyền có trong {@link PermissionRegistry#LITE_ALLOWED_BY_MODULE}.
     */
    private static Map<String, Object> enforceLiteSeat(Map<String, Object> permissions) {
        Map<String, Object> restricted = new LinkedHashMap<>(permissions);
        restricted.put("copilot", module("OFF"));

        for (Map.Entry<String, Set<String>> entry : PermissionRegistry.LITE_ALLOWED_BY_MODULE.entrySet()) {
            String moduleKey = entry.getKey();
            Set<String> allowedKeys = entry.getValue();
            Object rawModule = restricted.get(moduleKey);
            if (!(rawModule instanceof Map<?, ?> modMap)) {
                continue;
            }
            String access = modMap.get("access") == null ? NONE : String.valueOf(modMap.get("access")).toUpperCase();
            if (NONE.equals(access) || "OFF".equals(access) || allowedKeys.isEmpty()) {
                restricted.put(moduleKey, Map.of("access", NONE, "granted", List.of()));
                continue;
            }
            List<String> filtered;
            if (ALL.equals(access)) {
                filtered = allowedKeys.stream().sorted().toList();
            } else if (modMap.get("granted") instanceof List<?> granted) {
                filtered = granted.stream()
                        .map(String::valueOf)
                        .filter(allowedKeys::contains)
                        .distinct()
                        .toList();
            } else {
                filtered = List.of();
            }
            restricted.put(moduleKey, filtered.isEmpty()
                    ? Map.of("access", NONE, "granted", List.of())
                    : some(filtered));
        }
        return PermissionDependencies.normalize(restricted);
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
                "inbox:view_team_inboxes",
                "inbox:view_service_queue",
                "inbox:reply_conversations",
                "inbox:edit_notes",
                "inbox:personal_macros")));
        result.put("knowledge", some(List.of(
                "knowledge:manage_content", "knowledge:draft_articles")));
        result.put("data_security", some(List.of(
                "data:access_lists", "data:profiles")));
        result.put("settings", some(List.of(
                "settings:profile_own", "settings:status")));
        List.of("reports", "automation", "outbound")
                .forEach(key -> result.put(key, module(NONE)));
        return Map.copyOf(result);
    }
}
