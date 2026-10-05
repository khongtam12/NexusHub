import type { ReactNode } from "react";
import { DashboardBanner } from "./dashboard/dashboard-banner";
import { DashboardFrame } from "./dashboard/dashboard-frame";
import { DashboardSidebar } from "./dashboard/dashboard-sidebar";
import { TenantLockBanner } from "./dashboard/tenant-lock-banner";

export function DashboardShell({ children }: { children: ReactNode }) {
  return (
    <div className="h-screen w-screen overflow-hidden bg-[#090a0d] text-white">
      <div className="flex h-full w-full gap-2.5 p-2.5 overflow-hidden">
        <DashboardSidebar />
        <main className="flex h-full min-w-0 flex-1 flex-col gap-2.5 overflow-hidden">
          {/* <DashboardBanner /> */}
          <TenantLockBanner />
          <DashboardFrame>{children}</DashboardFrame>
        </main>
      </div>
    </div>
  );
}
