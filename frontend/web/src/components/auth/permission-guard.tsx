"use client";

import type { ReactNode } from "react";
import { usePathname } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { usePermissions } from "@/hooks/use-permissions";
import { ForbiddenState } from "./forbidden-state";

/**
 * Chặn cả trang theo ROUTE_RULES. Chỉ ẩn UI; quyền thật do backend/gateway kiểm tra.
 */
export function PermissionGuard({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const initialized = useAuthStore((state) => state.initialized);
  const systemRole = useAuthStore((state) => state.user?.systemRole);
  const { canAccessRoute } = usePermissions();

  // Chờ auth khởi tạo để không nhấp nháy 403; system admin được DashboardRoleGuard chuyển hướng riêng.
  if (!initialized || (systemRole && systemRole !== "USER")) {
    return <>{children}</>;
  }

  if (!canAccessRoute(pathname)) {
    return <ForbiddenState />;
  }

  return <>{children}</>;
}
