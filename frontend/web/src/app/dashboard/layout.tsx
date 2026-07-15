import type { ReactNode } from "react";
import { AuthBootstrap } from "@/components/auth/auth-bootstrap";
import { DashboardShell } from "@/components/shell/dashboard-shell";

export default function DashboardLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <DashboardShell>
      <AuthBootstrap />
      {children}
    </DashboardShell>
  );
}
