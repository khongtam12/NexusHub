"use client";

import { Button, Result } from "antd";
import { useRouter } from "next/navigation";
import { authService } from "@/services/auth.service";

/**
 * Trang từ chối truy cập cho tài khoản đã đăng nhập nhưng systemRole là USER.
 *
 * Cố ý hiện trang này thay vì im lặng redirect (docs/admin-frontend-plan.md, F0 mục 4) —
 * một người dùng thường lỡ vào /admin cần biết rõ họ không có quyền, không phải bị đẩy đi
 * đâu đó mà không hiểu vì sao.
 */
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
