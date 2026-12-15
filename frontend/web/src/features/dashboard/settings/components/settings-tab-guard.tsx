"use client";

import { useEffect, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { AlertTriangle, LockKeyhole } from "lucide-react";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { ForbiddenState } from "@/components/auth/forbidden-state";
import { canAccessSettingsTab, firstAccessibleSettingsTab } from "../settings-nav";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PLAN_FEATURE_LABELS, SETTINGS_TAB_FEATURES } from "@/constants/plan-features";
import { PlanUpgradeModal } from "@/components/subscription/plan-upgrade-modal";

interface SettingsTabGuardProps {
  tab: string;
  /** true nếu URL có ?tab=..., false nếu đang dùng tab mặc định. */
  explicit: boolean;
  children: ReactNode;
}

/**
 * Chặn từng tab của trang Settings theo quyền (route guard chỉ phân biệt được theo đường dẫn).
 * Vào /dashboard/settings không kèm tab mà không mở được tab mặc định thì chuyển sang tab đầu tiên được phép.
 */
export function SettingsTabGuard({ tab, explicit, children }: SettingsTabGuardProps) {
  const router = useRouter();
  const { can, canAny, isLoading } = usePermissions();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const plan = useSubscriptionEntitlements();

  const allowed = !isLoading && canAccessSettingsTab(tab, canAny);
  const fallbackTab = !isLoading && !allowed && !explicit ? firstAccessibleSettingsTab(canAny) : null;

  useEffect(() => {
    if (fallbackTab) {
      router.replace(`/dashboard/settings?tab=${encodeURIComponent(fallbackTab)}`);
    }
  }, [fallbackTab, router]);

  // Chưa biết quyền hoặc đang chuyển tab: không render để tab bị cấm không gọi API.
  if (isLoading || fallbackTab) return null;
  if (!allowed) return <ForbiddenState />;
  const requiredFeature = SETTINGS_TAB_FEATURES[tab];
  if (requiredFeature && plan.loading) return null;
  if (requiredFeature && !plan.entitlements) {
    return (
      <div className="flex min-h-[520px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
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
  if (requiredFeature && !plan.hasFeature(requiredFeature)) {
    if (plan.isSuspendedLocked) {
      return (
        <div className="flex min-h-[520px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
          <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-red-500/25 bg-red-500/10 text-red-300">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <p className="text-sm font-semibold text-white">Workspace subscription is suspended</p>
          <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
            Access to this setting is temporarily suspended. Please contact support for assistance.
          </p>
        </div>
      );
    }
    if (!canManageBilling) {
      const featureName = PLAN_FEATURE_LABELS[requiredFeature] ?? "This feature";
      return (
        <div className="flex min-h-[520px] flex-1 flex-col items-center justify-center bg-[#090a0d] px-6 text-center">
          <div className="mb-3 flex h-12 w-12 items-center justify-center rounded-2xl border border-white/10 bg-white/5 text-slate-300">
            <LockKeyhole className="h-5 w-5" />
          </div>
          <p className="text-sm font-semibold text-white">{featureName} is locked</p>
          <p className="mt-1 max-w-md text-xs leading-5 text-slate-400">
            This feature is not included in your workspace&apos;s current plan. Please contact a workspace owner to upgrade.
          </p>
        </div>
      );
    }

    return (
      <div className="relative min-h-[520px] flex-1 bg-[#090a0d]">
        <PlanUpgradeModal
          featureKey={requiredFeature}
          onClose={() => router.replace("/dashboard/settings")}
        />
      </div>
    );
  }
  return <>{children}</>;
}
