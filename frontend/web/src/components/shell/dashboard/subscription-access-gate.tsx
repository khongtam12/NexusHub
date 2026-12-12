"use client";

import type { ReactNode } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { AlertTriangle, Loader2, ShieldAlert } from "lucide-react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

const ALWAYS_ALLOWED_PREFIXES = ["/dashboard/profile"];

const EXPIRED_RECOVERY_PREFIXES = [
  "/dashboard/settings",
  "/dashboard/knowledge",
];

const SUSPENDED_BILLING_PREFIXES = ["/dashboard/settings"];

function matchesRoutePrefix(path: string, prefix: string): boolean {
  return path === prefix || path.startsWith(`${prefix}/`);
}

export function isRouteBlockedBySubscription(options: {
  pathname: string | null;
  isExpiredRecovery: boolean;
  isSuspendedLocked: boolean;
  canManageBilling: boolean;
}): boolean {
  const { pathname, isExpiredRecovery, isSuspendedLocked, canManageBilling } =
    options;
  const path = pathname ?? "";

  if (ALWAYS_ALLOWED_PREFIXES.some((prefix) => matchesRoutePrefix(path, prefix))) {
    return false;
  }

  if (isSuspendedLocked) {
    if (!canManageBilling) return true;
    return !SUSPENDED_BILLING_PREFIXES.some((prefix) =>
      matchesRoutePrefix(path, prefix),
    );
  }

  if (isExpiredRecovery) {
    if (!canManageBilling) return true;
    return !EXPIRED_RECOVERY_PREFIXES.some((prefix) =>
      matchesRoutePrefix(path, prefix),
    );
  }

  return false;
}

export function SubscriptionAccessGate({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const {
    overview,
    entitlements,
    isExpiredRecovery,
    isSuspendedLocked,
    loading,
  } = useSubscriptionEntitlements();
  const { can, isLoading: permissionsLoading } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);

  if (loading || permissionsLoading) {
    return (
      <div className="flex flex-1 items-center justify-center bg-[#090a0d] text-slate-400">
        <Loader2 className="h-5 w-5 animate-spin text-slate-500" />
      </div>
    );
  }

  const blocked = isRouteBlockedBySubscription({
    pathname,
    isExpiredRecovery,
    isSuspendedLocked,
    canManageBilling,
  });

  if (!blocked) {
    return <>{children}</>;
  }

  const planLabel = overview?.planName ?? entitlements?.planCode ?? "current";

  if (isSuspendedLocked) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-md rounded-2xl border border-red-500/30 bg-[#12131a] p-6 text-center shadow-2xl">
          <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl border border-red-500/35 bg-red-500/15 text-red-400">
            <ShieldAlert className="h-6 w-6" />
          </div>
          <h2 className="mt-4 text-base font-semibold text-white">
            Workspace subscription is suspended
          </h2>
          <p className="mt-2 text-xs leading-5 text-slate-300">
            {canManageBilling
              ? "Workspace operations and self-service plan changes are temporarily locked. Please contact support to restore access."
              : "This workspace is temporarily unavailable because its subscription is suspended. Please contact a workspace owner or admin."}
          </p>
          {canManageBilling && (
            <div className="mt-5 flex flex-wrap items-center justify-center gap-2.5">
              <Link
                href="/dashboard/settings?tab=subscription"
                className="inline-flex h-9 items-center rounded-xl border border-white/15 bg-white/5 px-4 text-xs font-medium text-white transition hover:bg-white/10"
              >
                View billing status
              </Link>
            </div>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="flex flex-1 items-center justify-center p-6">
      <div className="w-full max-w-md rounded-2xl border border-rose-500/30 bg-[#12131a] p-6 text-center shadow-2xl">
        <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-2xl border border-rose-500/35 bg-rose-500/15 text-rose-400">
          <AlertTriangle className="h-6 w-6" />
        </div>
        <h2 className="mt-4 text-base font-semibold text-white">
          Your {planLabel} subscription has expired
        </h2>
        <p className="mt-2 text-xs leading-5 text-slate-300">
          {canManageBilling
            ? "Workspace operations and AI replies are paused. Renew your plan to resume full access, or clean up Knowledge storage if you want to switch to a lower plan."
            : "Workspace operations and AI replies are paused. Please contact a workspace owner or admin to renew the subscription."}
        </p>
        {canManageBilling && (
          <div className="mt-5 flex flex-wrap items-center justify-center gap-2.5">
            <Link
              href="/dashboard/knowledge/sources"
              className="inline-flex h-9 items-center rounded-xl border border-white/15 bg-white/5 px-4 text-xs font-medium text-white transition hover:bg-white/10"
            >
              Clean up Knowledge
            </Link>
            <Link
              href="/dashboard/settings?tab=subscription"
              className="inline-flex h-9 items-center rounded-xl bg-indigo-600 px-4 text-xs font-semibold text-white transition hover:bg-indigo-500"
            >
              Renew plan
            </Link>
          </div>
        )}
      </div>
    </div>
  );
}
