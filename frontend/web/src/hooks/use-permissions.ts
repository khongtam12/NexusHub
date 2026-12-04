import { useMemo } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { findRouteRule } from "@/constants/route-access";

export type ConversationAccessScope =
    | "ALL_CONVERSATIONS"
    | "ASSIGNED_TO_THEM_ONLY"
    | "ASSIGNED_TO_THEIR_TEAMS_ONLY"
    | "ALL_EXCEPT_ASSIGNED_TO"
    | "MENTIONS_OR_URL_ONLY";

export interface UserPermissionState {
    role?: string;
    tenantRole?: string;
    conversationAccess?: ConversationAccessScope;
    permissions?: string[];
}

type PermissionDetail = {
    access?: string;
    granted?: unknown;
};

export function usePermissions(userState?: UserPermissionState) {
    const currentUser = useAuthStore((state) => state.user);
    const authLoading = useAuthStore((state) => state.loading);
    const initialized = useAuthStore((state) => state.initialized);
    const user = userState || currentUser;

    const legacyRole = user && "role" in user && typeof user.role === "string"
        ? user.role
        : undefined;
    const userRole = (user?.tenantRole || legacyRole || "MEMBER").toUpperCase();
    const scope = user?.conversationAccess;

    const { permissionSet, copilotAccess, disabledModules } = useMemo(() => {
        const rawPermissions = user?.permissions || [];
        const resultKeys = new Set<string>();
        const offModules = new Set<string>();
        let resolvedCopilotAccess: string | null = null;

        rawPermissions.forEach((item: string) => {
            if (!item) return;
            // Xử lý nếu Backend trả về chuỗi JSON string: "{\"inbox\":{\"access\":\"ALL\"}}"
            if (typeof item === "string" && item.trim().startsWith("{")) {
                try {
                    const parsed = JSON.parse(item);
                    Object.entries(parsed).forEach(([moduleKey, detail]) => {
                        const moduleDetail = detail as PermissionDetail;
                        const access = moduleDetail?.access;
                        const granted = moduleDetail?.granted;
                        const normalizedAccess = typeof access === "string" ? access.toUpperCase() : "";

                        if (moduleKey === "copilot" && normalizedAccess) {
                            resolvedCopilotAccess = normalizedAccess;
                        }

                        if (normalizedAccess === "NONE" || normalizedAccess === "OFF") {
                            offModules.add(moduleKey);
                        } else if (normalizedAccess === "ALL" || normalizedAccess === "FULL") {
                            resultKeys.add(`${moduleKey}:*`);
                        } else if (Array.isArray(granted) && granted.length > 0) {
                            granted.forEach((gKey) => {
                                if (typeof gKey === "string") {
                                    resultKeys.add(gKey);
                                }
                            });
                        }
                    });
                } catch {
                    resultKeys.add(item);
                }
            } else {
                resultKeys.add(item);
            }
        });

        return { permissionSet: resultKeys, copilotAccess: resolvedCopilotAccess, disabledModules: offModules };
    }, [user?.permissions]);

    const isSuperAdmin = userRole === "OWNER" || userRole === "SYS_OWNER" || userRole === "SYS_ADMIN";
    const copilotEnabled = isSuperAdmin || (copilotAccess !== "OFF" && copilotAccess !== "NONE");

    const PREFIX_TO_MODULE: Record<string, string> = {
        data: "data_security",
    };

    const hasModuleWildcard = (permissionKey: string): boolean => {
        const [prefix] = permissionKey.split(":");
        if (!prefix) return false;
        const moduleKey = PREFIX_TO_MODULE[prefix] ?? prefix;
        return permissionSet.has(`${prefix}:*`) || permissionSet.has(`${moduleKey}:*`);
    };

    const hasPermission = (permissionKey: string): boolean => {
        if (!isSuperAdmin) {
            const [prefix] = permissionKey.split(":");
            const moduleKey = prefix ? (PREFIX_TO_MODULE[prefix] ?? prefix) : "";
            if (moduleKey && disabledModules.has(moduleKey)) {
                return false;
            }
        }
        if (permissionKey === "inbox:view_all_conversations") {
            return scope === "ALL_CONVERSATIONS";
        }
        if (permissionKey === "inbox:view_mentions") {
            return isSuperAdmin ||
                scope === "ALL_CONVERSATIONS" ||
                scope === "ASSIGNED_TO_THEIR_TEAMS_ONLY" ||
                scope === "ASSIGNED_TO_THEM_ONLY" ||
                scope === "MENTIONS_OR_URL_ONLY";
        }
        if (isSuperAdmin) return true;

        if (permissionKey === "inbox:view_team_inboxes") {
            return (permissionSet.has("inbox:view_team_inboxes") || hasModuleWildcard(permissionKey)) &&
                (scope === "ALL_CONVERSATIONS" || scope === "ASSIGNED_TO_THEIR_TEAMS_ONLY");
        }
        if (permissionKey === "inbox:view_assigned_to_me") {
            return scope === "ALL_CONVERSATIONS" ||
                scope === "ASSIGNED_TO_THEIR_TEAMS_ONLY" ||
                scope === "ASSIGNED_TO_THEM_ONLY";
        }
        return permissionSet.has(permissionKey) || hasModuleWildcard(permissionKey);
    };

    const canAny = (permissionKeys: string[]): boolean =>
        permissionKeys.some((key) => hasPermission(key));

    const canAccessRoute = (pathname: string): boolean => {
        const rule = findRouteRule(pathname);
        if (!rule) return true;
        return canAny(rule.anyOf);
    };

    return {
        hasPermission,
        can: hasPermission,
        canAny,
        canAccessRoute,
        isSuperAdmin,
        copilotEnabled,
        userRole,
        permissionSet,
        isLoading: authLoading || !initialized,
    };
}
