"use client";

import { useEffect, useState, type ReactNode } from "react";
import { useRouter, usePathname } from "next/navigation";
import { Spin } from "antd";
import { authService } from "@/services/auth.service";
import { AdminAccessDenied } from "./admin-access-denied";

type GuardStatus = "checking" | "allowed" | "denied";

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
