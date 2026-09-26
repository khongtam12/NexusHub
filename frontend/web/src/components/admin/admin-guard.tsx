"use client";

import { useEffect, useState, type ReactNode } from "react";
import { useRouter, usePathname } from "next/navigation";
import { Spin } from "antd";
import { authService } from "@/services/auth.service";
import { AdminAccessDenied } from "./admin-access-denied";

type GuardStatus = "checking" | "allowed" | "denied";

/**
 * Guard cho toàn bộ khu vực /admin (trừ /admin/login, nằm ngoài nhóm layout này).
 *
 * Luôn tự gọi /auth/me khi mount, không dựa vào cờ `initialized` dùng chung với
 * AuthBootstrap của khu vực tenant — cờ đó do một component khác sở hữu vòng đời, và đây là
 * một ranh giới có ý nghĩa bảo mật nên không nên tin trạng thái do nơi khác quyết định khi
 * đặt chân vào đây, dù có tốn thêm một lần gọi mạng.
 *
 * Hai kết cục khi không phải admin: CHƯA đăng nhập → điều hướng /admin/login (redirect, vì
 * chưa có gì để mất); ĐÃ đăng nhập nhưng không phải admin → hiện trang từ chối tại chỗ,
 * không im lặng điều hướng (docs/admin-frontend-plan.md, F0 mục 4).
 */
export function AdminGuard({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const [status, setStatus] = useState<GuardStatus>("checking");

  useEffect(() => {
    let active = true;

    (async () => {
      const user = await authService.getCurrentUser();
      if (!active) return;

      if (!user) {
        const redirect = pathname ? `?redirect=${encodeURIComponent(pathname)}` : "";
        router.replace(`/admin/login${redirect}`);
        return;
      }

      const role = user.systemRole;
      if (role !== "SUPER_ADMIN" && role !== "SUPPORT_ADMIN") {
        setStatus("denied");
        return;
      }

      setStatus("allowed");
    })();

    return () => {
      active = false;
    };
  }, [pathname, router]);

  if (status === "checking") {
    return (
      <div className="flex min-h-screen items-center justify-center bg-[#090a0d]">
        <Spin size="large" />
      </div>
    );
  }

  if (status === "denied") {
    return <AdminAccessDenied />;
  }

  return <>{children}</>;
}
