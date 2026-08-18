"use client";

import React from "react";
import { usePermissions, UserPermissionState } from "@/hooks/use-permissions";

interface CanProps {
    permission: string;
    user?: UserPermissionState;
    children: React.ReactNode;
    fallback?: React.ReactNode;
}

export function Can({ permission, user, children, fallback = null }: CanProps) {
    const { hasPermission } = usePermissions(user);

    if (!hasPermission(permission)) {
        return <>{fallback}</>;
    }

    return <>{children}</>;
}
