"use client";

import { useEffect, type ReactNode } from "react";
import { useRouter } from "next/navigation";
import { usePermissions } from "@/hooks/use-permissions";
import { ForbiddenState } from "@/components/auth/forbidden-state";
import { canAccessSettingsTab, firstAccessibleSettingsTab } from "../settings-nav";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { SETTINGS_TAB_FEATURES } from "@/constants/plan-features";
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
  const { canAny, isLoading } = usePermissions();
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
  if (requiredFeature && (!plan.entitlements || !plan.hasFeature(requiredFeature))) {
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
