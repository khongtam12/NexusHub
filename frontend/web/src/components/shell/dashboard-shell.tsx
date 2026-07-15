import type { ReactNode } from "react";
import { DashboardBanner } from "./dashboard/dashboard-banner";
import { DashboardFrame } from "./dashboard/dashboard-frame";
import { DashboardSidebar } from "./dashboard/dashboard-sidebar";

export function DashboardShell({ children }: { children: ReactNode }) {
  return (
    <div className="min-h-screen overflow-hidden bg-[#090a0d] text-white">
      <div className="mx-auto flex min-h-screen w-full gap-3 p-3">
        <DashboardSidebar />
        <main className="flex min-w-0 flex-1 flex-col gap-3">
          <DashboardBanner />
          <DashboardFrame>{children}</DashboardFrame>
        </main>
      </div>
    </div>
  );
}
