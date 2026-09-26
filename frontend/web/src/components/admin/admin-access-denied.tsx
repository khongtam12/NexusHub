"use client";

import { Button, Result } from "antd";
import { useRouter } from "next/navigation";
import { authService } from "@/services/auth.service";

export function AdminAccessDenied() {
  const router = useRouter();

  const handleBackToApp = async () => {
    router.push("/dashboard");
  };

  const handleSwitchAccount = async () => {
    await authService.logout();
    router.replace("/admin/login");
  };

  return (
    <div className="flex min-h-screen items-center justify-center bg-[#090a0d]">
      <Result
        status="403"
        title="Không có quyền truy cập"
        subTitle="Tài khoản hiện tại không phải tài khoản vận hành hệ thống. Khu vực này chỉ dành cho SUPPORT_ADMIN và SUPER_ADMIN."
        extra={[
          <Button key="app" type="primary" onClick={handleBackToApp}>
            Về ứng dụng
          </Button>,
          <Button key="switch" onClick={handleSwitchAccount}>
            Đăng xuất, đăng nhập bằng tài khoản khác
          </Button>,
        ]}
      />
    </div>
  );
}
