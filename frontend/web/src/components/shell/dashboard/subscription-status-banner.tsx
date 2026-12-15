"use client";

import Link from "next/link";
import { usePathname } from "next/navigation";
import { AlertTriangle, Mail, ShieldAlert } from "lucide-react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { buildSupportMailto } from "@/constants/support";
import { isRouteBlockedBySubscription } from "./subscription-access-gate";

export function SubscriptionStatusBanner() {
  const {
    overview,
    entitlements,
    accessMode,
    isExpiredRecovery,
    isSuspendedLocked,
    loading,
  } = useSubscriptionEntitlements();
  const pathname = usePathname();
  const { can, isLoading: permissionsLoading } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);

  if (loading || permissionsLoading || (!overview && !entitlements)) {
    return null;
  }

  if (
    isRouteBlockedBySubscription({
      pathname,
      isExpiredRecovery,
      isSuspendedLocked,
      canManageBilling,
    })
  ) {
    return null;
  }

  const planLabel = overview?.planName ?? entitlements?.planCode ?? "current";

  if (isSuspendedLocked) {
    const supportHref = buildSupportMailto({
      subject: overview?.tenantId
        ? `Suspended Workspace Support (${overview.tenantId})`
        : "Suspended Workspace Support",
      tenantId: overview?.tenantId ?? null,
      planName: planLabel,
      status: "SUSPENDED",
    });
    return (
      <div
        role="alert"
        className="shrink-0 rounded-2xl border border-red-500/35 bg-red-500/12 px-4 py-3 text-xs text-red-100 shadow-lg shadow-red-950/20"
      >
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0 text-red-400" />
            <div>
              <p className="font-semibold text-red-200">
                Workspace subscription is suspended
              </p>
              <p className="mt-0.5 text-[11px] leading-4 text-red-100/85">
                {canManageBilling
                  ? "Workspace operations and self-service plan changes are temporarily locked. Please contact support to resolve this issue."
                  : "Workspace operations are temporarily unavailable. Please contact a workspace owner or admin."}
              </p>
            </div>
          </div>
          {canManageBilling && (
            <a
              href={supportHref}
              className="inline-flex h-8 shrink-0 items-center gap-1.5 rounded-lg border border-red-400/40 bg-red-500/20 px-3 text-[11px] font-semibold text-red-100 transition hover:bg-red-500/30"
            >
              <Mail className="h-3.5 w-3.5" />
              Contact support
            </a>
          )}
        </div>
      </div>
    );
  }

  if (isExpiredRecovery) {
    return (
      <div
        role="alert"
        className="shrink-0 rounded-2xl border border-rose-500/35 bg-rose-500/12 px-4 py-3 text-xs text-rose-100 shadow-lg shadow-rose-950/20"
      >
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-start gap-2.5">
            <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-rose-400" />
            <div>
              <p className="font-semibold text-rose-200">
                Your {planLabel} subscription has expired
              </p>
              <p className="mt-0.5 text-[11px] leading-4 text-rose-100/85">
                Workspace operations and AI replies are paused.{" "}
                {canManageBilling
                  ? "You can still inspect or clean up resources and renew or choose a plan below."
                  : "Please contact a workspace owner or admin to renew the subscription."}
              </p>
            </div>
          </div>
          {canManageBilling && (
            <div className="flex shrink-0 items-center gap-2">
              <Link
                href="/dashboard/knowledge/sources"
                className="inline-flex h-8 items-center rounded-lg border border-white/15 bg-white/5 px-3 text-[11px] font-medium text-white transition hover:bg-white/10"
              >
                Clean up Knowledge
              </Link>
              <Link
                href="/dashboard/settings?tab=subscription"
                className="inline-flex h-8 items-center rounded-lg bg-indigo-600 px-3 text-[11px] font-semibold text-white transition hover:bg-indigo-500"
              >
                Renew plan
              </Link>
            </div>
          )}
        </div>
      </div>
    );
  }

  if (overview?.status === "PAST_DUE" && accessMode === "FULL" && canManageBilling) {
    return (
      <div
        role="alert"
        className="shrink-0 rounded-2xl border border-amber-500/35 bg-amber-500/12 px-4 py-2.5 text-xs text-amber-100"
      >
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <AlertTriangle className="h-4 w-4 shrink-0 text-amber-300" />
            <p className="text-[11px] leading-4 text-amber-100">
              <strong className="text-amber-200">Payment past due:</strong>{" "}
              Your workspace is currently in a temporary grace period. Resolve
              your payment soon to avoid service interruption.
            </p>
          </div>
          <Link
            href="/dashboard/settings?tab=subscription"
            className="inline-flex h-7 shrink-0 items-center rounded-lg border border-amber-400/40 bg-amber-500/20 px-3 text-[11px] font-semibold text-amber-100 transition hover:bg-amber-500/30"
          >
            Fix payment
          </Link>
        </div>
      </div>
    );
  }

  return null;
}
