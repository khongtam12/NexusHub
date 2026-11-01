package iuh.fit.membershipservice.service;

import iuh.fit.membershipservice.model.MembershipRole;

import java.util.List;
import java.util.Map;

public final class RolePermissionDefaults {

    private static final Map<String, Object> ALL_ACCESS = Map.of("access", "ALL");

    private static final Map<String, Object> AGENT = Map.of(
            "conversation_access", Map.of("access", "ALL_CONVERSATIONS"),
            "inbox", ALL_ACCESS,
            "knowledge", ALL_ACCESS);

    private static final Map<String, Object> ADMIN = Map.of(
            "conversation_access", Map.of("access", "ALL_CONVERSATIONS"),
            "settings", Map.of(
                    "access", "SOME",
                    "granted", List.of(
                            "settings:general",
                            "settings:teammates",
                            "settings:profile_own",
                            "settings:profile_others",
                            "settings:teams",
                            "settings:status",
                            "settings:messenger",
                            "settings:proactive_support",
                            "settings:sender_domain")),
            "inbox", ALL_ACCESS,
            "reports", ALL_ACCESS,
            "knowledge", ALL_ACCESS,
            "data_security", ALL_ACCESS,
            "apps_integrations", ALL_ACCESS,
            "automation", ALL_ACCESS,
            "operator", ALL_ACCESS,
            "outbound", ALL_ACCESS);

    private RolePermissionDefaults() {
    }

    public static Map<String, Object> forRole(MembershipRole role) {
        return role == MembershipRole.ADMIN ? ADMIN : AGENT;
    }
}
