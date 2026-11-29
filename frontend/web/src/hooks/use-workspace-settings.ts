"use client";

import { useEffect, useState } from "react";
import { useActiveWorkspace } from "./use-active-workspace";
import { workspaceService, type WorkspaceSettings } from "@/services/workspace.service";

const settingsCache = new Map<string, WorkspaceSettings>();

const DEFAULT_FLAGS: Pick<WorkspaceSettings, "enableCompanies" | "showAttribution"> = {
  enableCompanies: true,
  showAttribution: true,
};

export const WORKSPACE_SETTINGS_CHANGED_EVENT = "workspace-settings-changed";

export function notifyWorkspaceSettingsChanged(updated: WorkspaceSettings) {
  if (updated.id) {
    settingsCache.set(updated.id, updated);
  }
  if (typeof window !== "undefined") {
    window.dispatchEvent(new CustomEvent(WORKSPACE_SETTINGS_CHANGED_EVENT, { detail: updated }));
  }
}

export function useWorkspaceSettings() {
  const tenantId = useActiveWorkspace();
  const [settings, setSettings] = useState<WorkspaceSettings | null>(() =>
    tenantId ? settingsCache.get(tenantId) ?? null : null,
  );

  useEffect(() => {
    if (!tenantId) {
      setSettings(null);
      return;
    }

    const cached = settingsCache.get(tenantId);
    if (cached) {
      setSettings(cached);
    }

    let cancelled = false;
    workspaceService
      .getSettings(tenantId)
      .then((data) => {
        if (cancelled) return;
        settingsCache.set(tenantId, data);
        setSettings(data);
      })
      .catch(() => {
        // Keep defaults / cached value if settings endpoint is temporarily unavailable
      });

    const handleChanged = (event: Event) => {
      const detail = (event as CustomEvent<WorkspaceSettings>).detail;
      if (detail && detail.id === tenantId) {
        settingsCache.set(tenantId, detail);
        setSettings(detail);
      }
    };

    window.addEventListener(WORKSPACE_SETTINGS_CHANGED_EVENT, handleChanged);
    return () => {
      cancelled = true;
      window.removeEventListener(WORKSPACE_SETTINGS_CHANGED_EVENT, handleChanged);
    };
  }, [tenantId]);

  return {
    settings,
    enableCompanies: settings?.enableCompanies ?? DEFAULT_FLAGS.enableCompanies,
    showAttribution: settings?.showAttribution ?? DEFAULT_FLAGS.showAttribution,
  };
}

