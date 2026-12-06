import type { ReactNode } from "react";
import { DashboardShell } from "@/components/shell/dashboard-shell";
import { DashboardRoleGuard } from "@/components/admin/dashboard-role-guard";
import { DashboardSessionGate } from "@/components/auth/dashboard-session-gate";
import { PermissionGuard } from "@/components/auth/permission-guard";
import { PlanRouteGuard } from "@/components/auth/plan-route-guard";
import { SubscriptionEntitlementsProvider } from "@/hooks/use-subscription-entitlements";
import { PlanUpgradeModalHost } from "@/components/subscription/plan-upgrade-modal-host";
import { GlobalRealtimeNotificationHost } from "@/components/notifications/global-realtime-notification-host";

export default function DashboardLayout({
  children,
}: {
  children: ReactNode;
}) {
  return (
    <DashboardSessionGate>
      <SubscriptionEntitlementsProvider>
        <GlobalRealtimeNotificationHost>
          <PlanUpgradeModalHost />
          <DashboardShell>
            <DashboardRoleGuard />
            <PermissionGuard>
              <PlanRouteGuard>{children}</PlanRouteGuard>
            </PermissionGuard>
          </DashboardShell>
        </GlobalRealtimeNotificationHost>
      </SubscriptionEntitlementsProvider>
    </DashboardSessionGate>
  );
}
