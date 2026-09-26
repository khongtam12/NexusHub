import type { ReactNode } from "react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { AdminGuard } from "@/components/admin/admin-guard";
import { AdminShell } from "@/components/admin/admin-shell";

/**
 * Nhóm route "(protected)" tách khỏi /admin/login: mọi thứ trong /admin/(protected)/** đi
 * qua AdminGuard, còn /admin/login là route anh em, KHÔNG lồng trong layout này — tránh vòng
 * lặp guard tự điều hướng vào chính route nó vừa điều hướng tới. "(protected)" là route
 * group của Next.js nên không xuất hiện trên URL: /admin vẫn là /admin.
 */
export default function AdminProtectedLayout({ children }: { children: ReactNode }) {
  return (
    <CrmAntdProvider>
      <AdminGuard>
        <AdminShell>{children}</AdminShell>
      </AdminGuard>
    </CrmAntdProvider>
  );
}
