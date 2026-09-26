"use client";

import { useEffect } from "react";
import { useRouter } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";

/**
 * Chiều ngược lại của AdminGuard (docs/admin-frontend-plan.md, F0 mục 6): một tài khoản
 * admin (không có tenant/membership nào, theo đúng mô hình tách nhóm) lỡ vào /dashboard sẽ
 * không tự vỡ ở bước chọn workspace nữa mà được đưa thẳng sang /admin.
 *
 * Không phải lớp bảo mật — admin dù vào được /dashboard cũng không có quyền gọi API sản
 * phẩm nào (xem admin-security-findings.md, A1). Đây thuần là tránh trải nghiệm vỡ.
 *
 * Chờ `initialized` mới xét để không redirect nhầm trong khoảnh khắc AuthBootstrap chưa kịp
 * nạp xong `systemRole`.
 */
export function DashboardRoleGuard() {
  const router = useRouter();
  const initialized = useAuthStore((state) => state.initialized);
  const systemRole = useAuthStore((state) => state.user?.systemRole);

  useEffect(() => {
    if (!initialized) return;
    if (systemRole && systemRole !== "USER") {
      router.replace("/admin");
    }
  }, [initialized, systemRole, router]);

  return null;
}
