"use client";

import { useEffect, useState } from "react";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PERMISSIONS } from "@/constants/permission-keys";
import { toast } from "@/components/ui/toast";
import { PlanUpgradeModal } from "./plan-upgrade-modal";

interface PlanUpgradeEventDetail {
  requirementKey?: string;
}

/**
 * Hosts one plan chooser for action-level backend denials.
 * Only users with billing permission (`settings:billing`) see the upgrade modal;
 * other teammates receive a non-intrusive notice instead.
 */
export function PlanUpgradeModalHost() {
  const { can } = usePermissions();
  const { overview, isSuspendedLocked } = useSubscriptionEntitlements();
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const [requirementKey, setRequirementKey] = useState<string | null>(null);

  useEffect(() => {
    const open = (event: Event) => {
      if (isSuspendedLocked) {
        toast.error(
          "Workspace subscription is suspended. Please contact support.",
        );
        return;
      }
      const detail = (event as CustomEvent<PlanUpgradeEventDetail>).detail;
      const nextKey = detail?.requirementKey || "CORE_INBOX";

      // When a paid downgrade is already scheduled, quota caps reflect the next period's plan
      // and the workspace cannot switch plans again — inform the user instead of opening an upgrade modal.
      if (overview?.scheduledPlanCode && nextKey.startsWith("MAX_")) {
        toast.info(
          `Resource creation is capped at your scheduled ${overview.scheduledPlanCode} plan limits until the next billing period.`,
        );
        return;
      }

      if (!canManageBilling) {
        toast.info(
          "This feature is not included in your workspace's current plan. Please contact a workspace owner.",
        );
        return;
      }
      setRequirementKey(nextKey);
    };
    window.addEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
    return () => window.removeEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
  }, [canManageBilling, isSuspendedLocked, overview?.scheduledPlanCode]);

  if (!canManageBilling || !requirementKey || isSuspendedLocked) return null;
  return (
    <PlanUpgradeModal
      featureKey={requirementKey}
      onClose={() => setRequirementKey(null)}
      onSuccess={() => setRequirementKey(null)}
    />
  );
}
