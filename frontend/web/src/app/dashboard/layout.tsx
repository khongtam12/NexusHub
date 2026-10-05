import type { ReactNode } from "react";
import { AuthBootstrap } from "@/components/auth/auth-bootstrap";
import { DashboardShell } from "@/components/shell/dashboard-shell";
import { DashboardRoleGuard } from "@/components/admin/dashboard-role-guard";

export default function DashboardLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <DashboardShell>
      <AuthBootstrap />
      <DashboardRoleGuard />
      {children}
    </DashboardShell>
  );
}
