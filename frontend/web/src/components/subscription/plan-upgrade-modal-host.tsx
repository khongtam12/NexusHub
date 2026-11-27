"use client";

import { useEffect, useState } from "react";
import { PLAN_UPGRADE_REQUIRED_EVENT } from "@/constants/plan-features";
import { PlanUpgradeModal } from "./plan-upgrade-modal";

interface PlanUpgradeEventDetail {
  requirementKey?: string;
}

/**
 * Hosts one plan chooser for action-level backend denials. Route-level denials
 * still render their modal directly, while stale UI or quota races arrive here.
 */
export function PlanUpgradeModalHost() {
  const [requirementKey, setRequirementKey] = useState<string | null>(null);

  useEffect(() => {
    const open = (event: Event) => {
      const detail = (event as CustomEvent<PlanUpgradeEventDetail>).detail;
      setRequirementKey(detail?.requirementKey || "CORE_INBOX");
    };
    window.addEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
    return () => window.removeEventListener(PLAN_UPGRADE_REQUIRED_EVENT, open);
  }, []);

  if (!requirementKey) return null;
  return (
    <PlanUpgradeModal
      featureKey={requirementKey}
      onClose={() => setRequirementKey(null)}
      onSuccess={() => setRequirementKey(null)}
    />
  );
}
