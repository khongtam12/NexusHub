import type { ReactNode } from "react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { AdminGuard } from "@/components/admin/admin-guard";

export default function AdminProtectedLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <CrmAntdProvider>
      <AdminGuard>{children}</AdminGuard>
    </CrmAntdProvider>
  );
}
