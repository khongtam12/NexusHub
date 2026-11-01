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
    const scope: ConversationAccessScope = user?.conversationAccess || "ALL_CONVERSATIONS";

    const permissionSet = useMemo(() => {
        const rawPermissions = user?.permissions || [];
        const resultKeys = new Set<string>();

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

                        if (access === "ALL" || access === "FULL") {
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

        return resultKeys;
    }, [user?.permissions]);

    const isSuperAdmin = userRole === "OWNER" || userRole === "SYS_OWNER" || userRole === "SYS_ADMIN";

    const hasModuleWildcard = (permissionKey: string): boolean => {
        const [moduleKey] = permissionKey.split(":");
        if (!moduleKey) return false;
        return permissionSet.has(`${moduleKey}:*`);
    };

    const hasPermission = (permissionKey: string): boolean => {
        if (isSuperAdmin) return true;

        if (permissionKey === "inbox:view_team_inboxes") {
            return (permissionSet.has("inbox:view_team_inboxes") || hasModuleWildcard(permissionKey)) &&
                (scope === "ALL_CONVERSATIONS" || scope === "ASSIGNED_TO_THEIR_TEAMS_ONLY");
        }
        if (permissionKey === "inbox:view_assigned_to_me") {
            return (permissionSet.has("inbox:view_assigned_to_me") || hasModuleWildcard(permissionKey)) &&
                scope !== "MENTIONS_OR_URL_ONLY";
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
        userRole,
        permissionSet,
        isLoading: authLoading || !initialized,
    };
}
