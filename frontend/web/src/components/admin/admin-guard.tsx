"use client";

import { Fragment, useEffect, useState, type ReactNode } from "react";
import { useRouter, usePathname } from "next/navigation";
import { Button, Result, Spin } from "antd";
import { authService } from "@/services/auth.service";
import { AdminAccessDenied } from "./admin-access-denied";
import { AdminShell } from "./admin-shell";

type RouteVerdictStatus =
  | "allowed"
  | "not_admin"
  | "super_admin_only"
  | "unavailable";

interface RouteVerdict {
  pathname: string | null;
  status: RouteVerdictStatus;
}

const SUPER_ADMIN_ONLY_PREFIXES = ["/admin/audit-logs"];

function isSuperAdminOnlyPath(pathname: string | null): boolean {
  if (!pathname) return false;
  return SUPER_ADMIN_ONLY_PREFIXES.some(
    (prefix) => pathname === prefix || pathname.startsWith(`${prefix}/`),
  );
}

export function AdminGuard({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const [shellAuthorized, setShellAuthorized] = useState(false);
  const [verdict, setVerdict] = useState<RouteVerdict | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let active = true;

    (async () => {
      const user = await authService.getCurrentUser({
        allowCachedOnError: false,
      });
      if (!active) return;

      if (!user) {
        setShellAuthorized(false);
        const redirect = pathname
          ? `?redirect=${encodeURIComponent(pathname)}`
          : "";
        router.replace(`/admin/login${redirect}`);
        return;
      }

      const role = user.systemRole;
      if (role !== "SUPER_ADMIN" && role !== "SUPPORT_ADMIN") {
        setShellAuthorized(false);
        setVerdict({ pathname, status: "not_admin" });
        return;
      }

      setShellAuthorized(true);
      if (role !== "SUPER_ADMIN" && isSuperAdminOnlyPath(pathname)) {
        setVerdict({ pathname, status: "super_admin_only" });
        return;
      }

      setVerdict({ pathname, status: "allowed" });
    })().catch(() => {
      if (active) {
        setVerdict({ pathname, status: "unavailable" });
      }
    });

    return () => {
      active = false;
    };
  }, [pathname, router, attempt]);

  // A verdict from a previous route must never mount the next route's children.
  const currentStatus =
    verdict?.pathname === pathname ? verdict.status : "checking";

  const retryVerification = () => {
    setVerdict(null);
    setAttempt((current) => current + 1);
  };

  if (!shellAuthorized) {
    if (currentStatus === "not_admin") {
      return <AdminAccessDenied reason="not_admin" />;
    }

    if (currentStatus === "unavailable") {
      return (
        <div className="flex min-h-screen items-center justify-center bg-[#090a0d] px-4">
          <Result
            status="error"
            title="Không xác minh được phiên quản trị"
            subTitle="Vui lòng kiểm tra kết nối mạng hoặc trạng thái hệ thống rồi thử lại."
            extra={
              <Button type="primary" onClick={retryVerification}>
                Thử lại
              </Button>
            }
          />
        </div>
      );
    }

    return (
      <div className="flex min-h-screen items-center justify-center bg-[#090a0d]">
        <Spin size="large" />
      </div>
    );
  }

  return (
    <AdminShell>
      {currentStatus === "checking" ? (
        <div className="flex min-h-[65vh] items-center justify-center">
          <Spin size="large" />
        </div>
      ) : currentStatus === "super_admin_only" ? (
        <AdminAccessDenied reason="super_admin_only" embedded />
      ) : currentStatus === "unavailable" ? (
        <div className="flex min-h-[65vh] items-center justify-center">
          <Result
            status="error"
            title="Không xác minh được phiên quản trị"
            subTitle="Không thể tải thông tin quyền hiện tại để mở trang này."
            extra={
              <Button type="primary" onClick={retryVerification}>
                Thử lại
              </Button>
            }
          />
        </div>
      ) : (
        <Fragment key={pathname}>{children}</Fragment>
      )}
    </AdminShell>
  );
}
