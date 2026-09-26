import { useAuthStore } from "@/stores/auth-store";
import type { SystemRole } from "@/services/admin.service";

/**
 * Vai trò hệ thống của người dùng hiện tại, đọc từ cùng một auth-store dùng chung với khu
 * vực tenant (quyết định "dùng chung cookie" ở docs/admin-frontend-plan.md mục 1). Không tự
 * gọi /auth/me — chỉ đọc state đã có, nơi gọi (AdminGuard) chịu trách nhiệm nạp trước.
 */
export function useAdminRole() {
  const systemRole = useAuthStore((state) => state.user?.systemRole) as SystemRole | undefined;

  const isSuperAdmin = systemRole === "SUPER_ADMIN";
  const isSupportAdmin = systemRole === "SUPPORT_ADMIN";

  return {
    systemRole,
    isSuperAdmin,
    isSupportAdmin,
    // Lớp tiện dụng cho giao diện (ẩn/hiện nút), KHÔNG phải lớp bảo mật — backend vẫn là
    // nơi quyết định, đúng như F3 mục 3 của plan.
    isAdmin: isSuperAdmin || isSupportAdmin,
  };
}
