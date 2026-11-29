"use client";

import { Button, Result } from "antd";
import { useRouter } from "next/navigation";
import { authService } from "@/services/auth.service";

export function AdminAccessDenied({
  reason = "not_admin",
  embedded = false,
}: {
  reason?: "not_admin" | "super_admin_only";
  embedded?: boolean;
}) {
  const router = useRouter();
  const superAdminOnly = reason === "super_admin_only";

  const handleSwitchAccount = async () => {
    await authService.logout();
    router.replace("/admin/login");
  };

  return (
    <div
      className={
        embedded
          ? "flex min-h-[65vh] items-center justify-center"
          : "flex min-h-screen items-center justify-center bg-[#090a0d]"
      }
    >
      <Result
        status="403"
        title="Không có quyền truy cập"
        subTitle={
          superAdminOnly
            ? "Trang này chỉ dành cho Quản trị cấp cao (SUPER_ADMIN)."
            : "Tài khoản hiện tại không phải tài khoản vận hành hệ thống. Khu vực này chỉ dành cho SUPPORT_ADMIN và SUPER_ADMIN."
        }
        extra={[
          <Button
            key="app"
            type="primary"
            onClick={() =>
              router.push(superAdminOnly ? "/admin" : "/dashboard")
            }
          >
            {superAdminOnly ? "Về trang Tổng quan" : "Về ứng dụng"}
          </Button>,
          <Button key="switch" onClick={handleSwitchAccount}>
            Đăng xuất, đăng nhập bằng tài khoản khác
          </Button>,
        ]}
      />
    </div>
  );
}
