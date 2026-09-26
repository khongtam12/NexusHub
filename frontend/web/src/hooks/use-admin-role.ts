import { useAuthStore } from "@/stores/auth-store";
import type { SystemRole } from "@/services/admin.service";

export function useAdminRole() {
  const systemRole = useAuthStore((state) => state.user?.systemRole) as SystemRole | undefined;

  const isSuperAdmin = systemRole === "SUPER_ADMIN";
  const isSupportAdmin = systemRole === "SUPPORT_ADMIN";

  return {
    systemRole,
    isSuperAdmin,
    isSupportAdmin,
    isAdmin: isSuperAdmin || isSupportAdmin,
  };
}
