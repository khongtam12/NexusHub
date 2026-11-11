"use client";

import { useEffect } from "react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { useSetupChecklistStore, type SetupStepId } from "./setup-checklist-store";

export interface SetupStep {
  id: SetupStepId;
  title: string;
  description: string;
  href: string;
  completed: boolean;
}

const STEP_DEFINITIONS: Omit<SetupStep, "completed">[] = [
  {
    id: "channel",
    title: "Connect a channel",
    description: "Bring conversations from your web widget, email, Facebook or Telegram into the inbox.",
    href: "/dashboard/settings?tab=web-widget",
  },
  {
    id: "teammates",
    title: "Invite your teammates",
    description: "Add teammates so conversations can be shared and assigned.",
    href: "/dashboard/settings?tab=teammates",
  },
  {
    id: "brand",
    title: "Add your brand logo",
    description: "Upload a logo for your default brand so customers recognize you.",
    href: "/dashboard/settings?tab=brands",
  },
  {
    id: "knowledge",
    title: "Add knowledge content",
    description: "Write articles or connect sources to power the Help Center and AI answers.",
    href: "/dashboard/knowledge",
  },
  {
    id: "fin",
    title: "Turn on Fin AI Agent",
    description: "Let Fin answer common questions instantly using your knowledge content.",
    href: "/dashboard/ai-agent",
  },
];

export function useSetupChecklist() {
  const tenantId = useActiveWorkspace();
  const { hasPermission, isLoading } = usePermissions();
  const visible = !isLoading && hasPermission(PERMISSIONS.settings.general);
  const status = useSetupChecklistStore((s) => (s.tenantId === tenantId ? s.status : null));
  const load = useSetupChecklistStore((s) => s.load);

  useEffect(() => {
    if (!visible || !tenantId) return;
    load(tenantId);
    const refresh = () => {
      if (document.visibilityState === "visible") load(tenantId, true);
    };
    window.addEventListener("focus", refresh);
    return () => window.removeEventListener("focus", refresh);
  }, [visible, tenantId, load]);

  const steps: SetupStep[] = STEP_DEFINITIONS.map((step) => ({
    ...step,
    completed: status?.[step.id] ?? false,
  }));
  const completedCount = steps.filter((s) => s.completed).length;

  return {
    visible,
    ready: status !== null,
    steps,
    completedCount,
    total: steps.length,
    allDone: status !== null && completedCount === steps.length,
  };
}
