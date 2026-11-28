"use client";

import type { ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { Loader2, LockKeyhole } from "lucide-react";
import { PlanUpgradeModal } from "@/components/subscription/plan-upgrade-modal";
import { PLAN_FEATURE_LABELS, planFeatureForRoute } from "@/constants/plan-features";
import { PERMISSIONS } from "@/constants/permission-keys";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";

export function PlanRouteGuard({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const { can } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const plan = useSubscriptionEntitlements();
  const requiredFeature = planFeatureForRoute(pathname);

  if (!requiredFeature) return <>{children}</>;

  if (plan.loading) {
    return (
      <div className="flex h-full flex-1 items-center justify-center bg-[#090a0d] text-sm text-slate-400">
        <Loader2 className="mr-2 h-4 w-4 animate-spin" /> Checking plan access…
      </div>
    );
  }

  if (plan.error && !plan.entitlements) {
    return (
      <div className="flex h-full min-h-[420px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
        <p className="text-sm font-semibold text-white">Plan access could not be checked</p>
        <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">{plan.error}</p>
        <button
          type="button"
          onClick={() => void plan.refresh()}
          className="mt-4 cursor-pointer rounded-lg border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-white hover:bg-white/10"
        >
          Try again
        </button>
      </div>
    );
  }

  if (!plan.entitlements || !plan.hasFeature(requiredFeature)) {
    if (!canManageBilling) {
      const featureName = PLAN_FEATURE_LABELS[requiredFeature] ?? "This feature";
      return (
        <div className="flex h-full min-h-[420px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
          <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-white/10 bg-white/5 text-slate-300">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <p className="text-sm font-semibold text-white">{featureName} is locked</p>
          <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
            This feature is not included in your workspace&apos;s current plan. Please contact a workspace owner to upgrade.
          </p>
          <button
            type="button"
            onClick={() => router.replace("/dashboard")}
            className="mt-4 cursor-pointer rounded-lg border border-white/10 bg-white/5 px-4 py-2 text-xs font-semibold text-white transition hover:bg-white/10"
          >
            Back to Dashboard
          </button>
        </div>
      );
    }

    return (
      <div className="relative h-full min-h-[420px] flex-1 bg-[#090a0d]">
        <PlanUpgradeModal featureKey={requiredFeature} onClose={() => router.replace("/dashboard")} />
      </div>
    );
  }

  return <>{children}</>;
}
