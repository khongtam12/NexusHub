"use client";

import { useEffect, useState } from "react";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { usePermissions } from "@/hooks/use-permissions";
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
  const canManageBilling = can(PERMISSIONS.settings.billing);
  const [requirementKey, setRequirementKey] = useState<string | null>(null);

  useEffect(() => {
    const open = (event: Event) => {
      if (!canManageBilling) {
        toast.info(
          "This feature is not included in your workspace's current plan. Please contact a workspace owner.",
        );
        return;
      }
      const detail = (event as CustomEvent<PlanUpgradeEventDetail>).detail;
      setRequirementKey(detail?.requirementKey || "CORE_INBOX");
    };
    window.addEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
    return () => window.removeEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
  }, [canManageBilling]);

  if (!canManageBilling || !requirementKey) return null;
  return (
    <PlanUpgradeModal
      featureKey={requirementKey}
      onClose={() => setRequirementKey(null)}
      onSuccess={() => setRequirementKey(null)}
    />
  );
}
