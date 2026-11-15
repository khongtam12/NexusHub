"use client";

import Link from "next/link";
import { LockKeyhole, RefreshCw } from "lucide-react";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";

const FEATURE_NAMES: Record<string, string> = {
  OFFICE_HOURS: "Office hours",
  SLA_POLICIES: "SLA policies",
  MULTIBRAND: "Multiple brands",
  MULTIPLE_TEAM_INBOXES: "Multiple team inboxes",
  ROUND_ROBIN_ASSIGNMENT: "Round-robin assignment",
  BALANCED_ASSIGNMENT: "Balanced workload assignment",
  ASSIGNMENT_LIMITS: "Assignment limits",
};

export const SETTINGS_TAB_FEATURES: Record<string, string> = {
  hours: "OFFICE_HOURS",
  slas: "SLA_POLICIES",
};

export function PlanAccessState({ featureKey }: { featureKey: string }) {
  const { overview, error, refresh } = useSubscriptionEntitlements();
  const featureName = FEATURE_NAMES[featureKey] ?? "This feature";

  return (
    <div className="flex min-h-[520px] flex-1 items-center justify-center bg-[#090a0d] p-6 text-white">
      <div className="w-full max-w-xl overflow-hidden rounded-2xl border border-violet-400/20 bg-[#12131a]">
        <div className="border-b border-white/8 bg-violet-400/[0.06] p-6">
          <div className="flex h-11 w-11 items-center justify-center rounded-xl border border-violet-400/20 bg-violet-400/10 text-violet-300">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <h1 className="mt-5 text-xl font-semibold">{featureName} is not in your current plan</h1>
          <p className="mt-2 max-w-md text-sm leading-6 text-slate-400">
            Your workspace is using {overview?.planName ?? overview?.planCode ?? "its current plan"}.
            Existing data stays safe; upgrade only when your team needs this capability.
          </p>
        </div>
        <div className="flex flex-col gap-3 p-6 sm:flex-row sm:items-center sm:justify-between">
          <p className="text-xs leading-5 text-slate-500">
            Workspace roles still control who can configure the feature after an upgrade.
          </p>
          <Link
            href="/dashboard/settings?tab=subscription"
            className="inline-flex h-10 shrink-0 items-center justify-center rounded-xl bg-violet-300 px-4 text-xs font-bold text-slate-950 transition hover:bg-violet-200"
          >
            View plans
          </Link>
        </div>
        {error && (
          <button
            type="button"
            onClick={() => void refresh()}
            className="mx-6 mb-6 inline-flex items-center gap-2 text-xs font-semibold text-amber-300"
          >
            <RefreshCw className="h-3.5 w-3.5" /> Retry plan check
          </button>
        )}
      </div>
    </div>
  );
}
