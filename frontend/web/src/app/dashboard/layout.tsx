import type { ReactNode } from "react";
import { DashboardShell } from "@/components/shell/dashboard-shell";
import { DashboardRoleGuard } from "@/components/admin/dashboard-role-guard";
import { PermissionGuard } from "@/components/auth/permission-guard";
import { PlanRouteGuard } from "@/components/auth/plan-route-guard";
import { SubscriptionEntitlementsProvider } from "@/hooks/use-subscription-entitlements";
import { PlanUpgradeModalHost } from "@/components/subscription/plan-upgrade-modal-host";

export default function DashboardLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <SubscriptionEntitlementsProvider>
      <PlanUpgradeModalHost />
      <DashboardShell>
        <DashboardRoleGuard />
        <PermissionGuard>
          <PlanRouteGuard>{children}</PlanRouteGuard>
        </PermissionGuard>
      </DashboardShell>
    </SubscriptionEntitlementsProvider>
  );
}
