"use client";

import React from "react";
import { usePermissions, UserPermissionState } from "@/hooks/use-permissions";

interface CanProps {
    /** Một quyền hoặc danh sách quyền (chỉ cần thỏa một). */
    permission: string | string[];
    user?: UserPermissionState;
    children: React.ReactNode;
    fallback?: React.ReactNode;
}

export function Can({ permission, user, children, fallback = null }: CanProps) {
    const { hasPermission, canAny } = usePermissions(user);

    const allowed = Array.isArray(permission) ? canAny(permission) : hasPermission(permission);
    if (!allowed) {
        return <>{fallback}</>;
    }

    return <>{children}</>;
}
