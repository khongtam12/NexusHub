"use client";

import type { ReactNode } from "react";
import { usePathname, useRouter } from "next/navigation";
import { AlertTriangle, Loader2, LockKeyhole } from "lucide-react";
import { PlanUpgradeModal } from "@/components/subscription/plan-upgrade-modal";
import { PLAN_FEATURE_LABELS, PLAN_FEATURES, planFeatureForRoute } from "@/constants/plan-features";
import { PERMISSIONS } from "@/constants/permission-keys";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { useAuthStore } from "@/stores/auth-store";

export function PlanRouteGuard({ children }: { children: ReactNode }) {
  const pathname = usePathname();
  const router = useRouter();
  const user = useAuthStore((state) => state.user);
  const { can } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const plan = useSubscriptionEntitlements();
  const requiredFeature = planFeatureForRoute(pathname);
  const isCleanupAdmin =
    user?.tenantRole === "OWNER" ||
    user?.tenantRole === "ADMIN" ||
    user?.systemRole === "SUPER_ADMIN" ||
    user?.systemRole === "SYSTEM_ADMIN";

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

  // Allow workspace Owner/Admin into Knowledge during EXPIRED_RECOVERY to inspect/delete files.
  if (plan.isExpiredRecovery && requiredFeature === PLAN_FEATURES.knowledgeBase && isCleanupAdmin) {
    return <>{children}</>;
  }

  if (!plan.entitlements) {
    return (
      <div className="flex h-full min-h-[420px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
        <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-amber-500/25 bg-amber-500/10 text-amber-300">
          <AlertTriangle className="h-5 w-5" />
        </div>
        <p className="text-sm font-semibold text-white">Unable to verify plan access</p>
        <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
          We couldn&apos;t load your workspace&apos;s subscription entitlements right now. Please try again.
        </p>
        <button
          type="button"
          onClick={() => void plan.refresh()}
          className="mt-4 cursor-pointer rounded-lg border border-white/15 bg-white/5 px-4 py-2 text-xs font-semibold text-white transition hover:bg-white/10"
        >
          Retry
        </button>
      </div>
    );
  }

  if (!plan.hasFeature(requiredFeature)) {
    const featureName = PLAN_FEATURE_LABELS[requiredFeature] ?? "This feature";
    if (plan.isSuspendedLocked) {
      return (
        <div className="flex h-full min-h-[420px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
          <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-red-500/20 bg-red-500/10 text-red-400">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <p className="text-sm font-semibold text-white">Workspace subscription is suspended</p>
          <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
            Access to {featureName.toLowerCase()} is temporarily suspended. Please contact support for assistance.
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

    if (!canManageBilling) {
      return (
        <div className="flex h-full min-h-[420px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
          <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-white/10 bg-white/5 text-slate-300">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <p className="text-sm font-semibold text-white">
            {plan.isExpiredRecovery ? "Subscription expired" : `${featureName} is locked`}
          </p>
          <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
            {plan.isExpiredRecovery
              ? "Your workspace subscription has expired. Please contact a workspace owner to renew."
              : "This feature is not included in your workspace's current plan. Please contact a workspace owner to upgrade."}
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
