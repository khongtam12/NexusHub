import type { ReactNode } from "react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { AdminGuard } from "@/components/admin/admin-guard";
import { AdminShell } from "@/components/admin/admin-shell";

export default function AdminProtectedLayout({ children }: { children: ReactNode }) {
  return (
    <CrmAntdProvider>
      <AdminGuard>
        <AdminShell>{children}</AdminShell>
      </AdminGuard>
    </CrmAntdProvider>
  );
}
