import { useAuthStore } from "@/stores/auth-store";

export function getBrowserTimezone() {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || "UTC";
}

export function getActiveTenantTimezone() {
    const activeTenantId =
        typeof window !== "undefined"
            ? localStorage.getItem("activeWorkspaceId")
            : null;

    const user = useAuthStore.getState().user as any;

    const tenants =
        user?.tenants ||
        user?.workspaces ||
        user?.memberships ||
        [];

    const activeTenant = tenants.find((tenant: any) => {
        return (
            tenant.tenantId === activeTenantId ||
            tenant.id === activeTenantId ||
            tenant.workspaceId === activeTenantId
        );
    });

    return (
        activeTenant?.timezone ||
        user?.activeTenant?.timezone ||
        user?.timezone ||
        getBrowserTimezone() ||
        "UTC"
    );
}
