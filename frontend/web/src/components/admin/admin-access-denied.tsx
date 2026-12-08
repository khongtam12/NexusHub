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
        title="Access denied"
        subTitle={
          superAdminOnly
            ? "This page is only for super admins (SUPER_ADMIN)."
            : "This account isn't a system operator account. This area is only for SUPPORT_ADMIN and SUPER_ADMIN."
        }
        extra={[
          <Button
            key="app"
            type="primary"
            onClick={() =>
              router.push(superAdminOnly ? "/admin" : "/dashboard")
            }
          >
            {superAdminOnly ? "Back to Overview" : "Back to the app"}
          </Button>,
          <Button key="switch" onClick={handleSwitchAccount}>
            Sign out and sign in with another account
          </Button>,
        ]}
      />
    </div>
  );
}
