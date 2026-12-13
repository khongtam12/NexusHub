"use client";

import { useState, type ReactNode } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { Check, Copy, Loader2, Mail } from "lucide-react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { usePermissions } from "@/hooks/use-permissions";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { PERMISSIONS } from "@/constants/permission-keys";
import { buildSupportMailto, SUPPORT_EMAIL } from "@/constants/support";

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
  const activeWorkspaceId = useActiveWorkspace();
  const [copiedId, setCopiedId] = useState(false);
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
  const workspaceId = overview?.tenantId ?? activeWorkspaceId ?? null;
  const supportHref = buildSupportMailto({
    subject: workspaceId
      ? `Suspended Workspace Support (${workspaceId})`
      : "Suspended Workspace Support",
    tenantId: workspaceId,
    planName: planLabel,
    status: "SUSPENDED",
  });

  const handleCopyWorkspaceId = async () => {
    if (!workspaceId || typeof navigator === "undefined" || !navigator.clipboard) {
      return;
    }
    try {
      await navigator.clipboard.writeText(workspaceId);
      setCopiedId(true);
      window.setTimeout(() => setCopiedId(false), 1800);
    } catch {
      // Ignore clipboard permission errors
    }
  };

  if (isSuspendedLocked) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <div className="w-full max-w-[440px] rounded-xl border border-white/[0.08] bg-[#111318] p-6 text-left">
          <div className="flex items-center gap-2 text-[11px] font-medium uppercase tracking-wider text-rose-400">
            <span className="h-1.5 w-1.5 rounded-full bg-rose-400" />
            Suspended
          </div>
          <h2 className="mt-2.5 text-base font-semibold tracking-tight text-white">
            This workspace is suspended
          </h2>
          <p className="mt-1.5 text-[13px] leading-5 text-slate-400">
            {canManageBilling
              ? `Access and billing changes are currently paused. Email ${SUPPORT_EMAIL} with your Workspace ID so our team can review and restore it.`
              : "Workspace access is temporarily paused. Please reach out to your workspace owner or admin."}
          </p>

          {canManageBilling && workspaceId && (
            <div className="mt-4 flex items-center justify-between gap-2 border-y border-white/[0.06] py-2.5">
              <div className="min-w-0">
                <span className="block text-[11px] text-slate-500">
                  Workspace ID
                </span>
                <code className="block truncate font-mono text-xs text-slate-200">
                  {workspaceId}
                </code>
              </div>
              <button
                type="button"
                onClick={() => void handleCopyWorkspaceId()}
                className="inline-flex h-7 shrink-0 cursor-pointer items-center gap-1.5 rounded-md border border-white/[0.08] bg-white/[0.03] px-2.5 text-xs font-medium text-slate-300 transition hover:bg-white/[0.08] hover:text-white"
              >
                {copiedId ? (
                  <>
                    <Check className="h-3.5 w-3.5 text-emerald-400" />
                    Copied
                  </>
                ) : (
                  <>
                    <Copy className="h-3.5 w-3.5" />
                    Copy
                  </>
                )}
              </button>
            </div>
          )}

          {canManageBilling && (
            <div className="mt-5 flex flex-wrap items-center gap-2.5">
              <a
                href={supportHref}
                className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-white px-4 text-xs font-semibold text-slate-950 transition hover:bg-slate-200"
              >
                <Mail className="h-3.5 w-3.5" />
                Contact support
              </a>
              <Link
                href="/dashboard/settings?tab=subscription"
                className="inline-flex h-9 items-center rounded-lg border border-white/[0.1] px-3.5 text-xs font-medium text-slate-300 transition hover:bg-white/[0.05] hover:text-white"
              >
                View billing
              </Link>
            </div>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="flex flex-1 items-center justify-center p-6">
      <div className="w-full max-w-[440px] rounded-xl border border-white/[0.08] bg-[#111318] p-6 text-left">
        <div className="flex items-center gap-2 text-[11px] font-medium uppercase tracking-wider text-amber-400">
          <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
          Subscription expired
        </div>
        <h2 className="mt-2.5 text-base font-semibold tracking-tight text-white">
          Your {planLabel} plan has expired
        </h2>
        <p className="mt-1.5 text-[13px] leading-5 text-slate-400">
          {canManageBilling
            ? "Inbox operations and AI replies are paused until you renew. If you plan to switch to a lower tier, you can clean up Knowledge storage first."
            : "Inbox operations and AI replies are paused. Please contact a workspace owner or admin to renew the plan."}
        </p>
        {canManageBilling && (
          <div className="mt-5 flex flex-wrap items-center gap-2.5">
            <Link
              href="/dashboard/settings?tab=subscription"
              className="inline-flex h-9 items-center rounded-lg bg-white px-4 text-xs font-semibold text-slate-950 transition hover:bg-slate-200"
            >
              Renew plan
            </Link>
            <Link
              href="/dashboard/knowledge/sources"
              className="inline-flex h-9 items-center rounded-lg border border-white/[0.1] px-3.5 text-xs font-medium text-slate-300 transition hover:bg-white/[0.05] hover:text-white"
            >
              Clean up Knowledge
            </Link>
          </div>
        )}
      </div>
    </div>
  );
}
