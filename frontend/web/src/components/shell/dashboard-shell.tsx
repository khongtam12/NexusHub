import type { ReactNode } from "react";
import Link from "next/link";
import { DashboardFrame } from "./dashboard/dashboard-frame";
import { DashboardSidebar } from "./dashboard/dashboard-sidebar";
import { TenantLockBanner } from "./dashboard/tenant-lock-banner";
import { SubscriptionStatusBanner } from "./dashboard/subscription-status-banner";
import { SubscriptionAccessGate } from "./dashboard/subscription-access-gate";
import { NexusHubMark } from "./marketing-shell";
import { SystemAnnouncementBanner } from "@/components/common/system-announcement-banner";
import { SystemAnnouncementBell } from "@/components/common/system-announcement-bell";
import { KnowledgeOverQuotaBanner } from "@/features/dashboard/knowledge/knowledge-over-quota-banner";

export function DashboardShell({ children }: { children: ReactNode }) {
  return (
    <div className="h-screen w-screen overflow-hidden bg-[#090a0d] text-white">
      <div className="flex h-full w-full flex-col gap-2.5 p-2.5 overflow-hidden lg:flex-row">
        <header className="flex shrink-0 items-center justify-between rounded-2xl border border-white/8 bg-[#0c0d11] px-3 py-2 lg:hidden">
          <Link
            href="/dashboard"
            className="inline-flex items-center gap-2.5 rounded-lg text-sm font-semibold text-white"
          >
            <NexusHubMark className="h-8 w-8 border border-white/15" />
            <span>Dashboard</span>
          </Link>
          <nav className="flex items-center gap-2 text-xs text-slate-300">
            <Link href="/dashboard" className="rounded-lg px-2.5 py-1.5 hover:bg-white/8 hover:text-white">
              Home
            </Link>
            <Link href="/dashboard/inbox" className="rounded-lg px-2.5 py-1.5 hover:bg-white/8 hover:text-white">
              Inbox
            </Link>
            <Link href="/dashboard/settings" className="rounded-lg px-2.5 py-1.5 hover:bg-white/8 hover:text-white">
              Settings
            </Link>
            <SystemAnnouncementBell placement="mobile" />
          </nav>
        </header>
        <DashboardSidebar />
        <main className="flex min-h-0 min-w-0 flex-1 flex-col gap-2.5 overflow-hidden">
          <SystemAnnouncementBanner />
          {/* <DashboardBanner /> */}
          <TenantLockBanner />
          <SubscriptionStatusBanner />
          <KnowledgeOverQuotaBanner />
          <DashboardFrame>
            <SubscriptionAccessGate>{children}</SubscriptionAccessGate>
          </DashboardFrame>
        </main>
      </div>
    </div>
  );
}
