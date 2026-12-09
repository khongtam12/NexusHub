"use client";

import { useCallback, useEffect, useSyncExternalStore } from "react";
import { useActiveWorkspace } from "./use-active-workspace";
import { workspaceService, type WorkspaceSettings } from "@/services/workspace.service";
import { useAuthStore } from "@/stores/auth-store";
import { createWorkspaceSettingsCache } from "@/utils/workspace-settings-cache";
import { isSupportedTimeZone } from "@/utils/workspace-time";

const settingsCache = createWorkspaceSettingsCache<WorkspaceSettings>();
const cacheKey = (userId: string, tenantId: string) => JSON.stringify([userId, tenantId]);
const getServerSnapshot = () => null;

const DEFAULT_FLAGS: Pick<WorkspaceSettings, "enableCompanies" | "showAttribution"> = {
  enableCompanies: true,
  showAttribution: true,
};

export function notifyWorkspaceSettingsChanged(updated: WorkspaceSettings, userId: string) {
  if (updated.id && userId) settingsCache.publish(cacheKey(userId, updated.id), updated);
}

export function useWorkspaceTimezone() {
  const { tenantId, settings } = useWorkspaceSettings();
  const profileTimezone = useAuthStore((state) =>
    tenantId && state.user?.lastActiveTenantId === tenantId ? state.user.timezone : undefined,
  );
  const settingTimezone = settings?.timezone;
  if (isSupportedTimeZone(settingTimezone)) return settingTimezone;
  return isSupportedTimeZone(profileTimezone) ? profileTimezone : "UTC";
}

// A scheduling edit must not use a temporary display fallback while Settings are loading.
export function useWorkspaceSchedulingTimezone() {
  const { settings } = useWorkspaceSettings();
  return isSupportedTimeZone(settings?.timezone) ? settings.timezone : null;
}

export function useWorkspaceSettings() {
  const tenantId = useActiveWorkspace();
  const userId = useAuthStore((state) => state.user?.id);
  const key = userId && tenantId ? cacheKey(userId, tenantId) : "";
  const subscribe = useCallback(
    (listener: () => void) => settingsCache.subscribe(key, listener),
    [key],
  );
  const getSnapshot = useCallback(() => settingsCache.get(key), [key]);
  const settings = useSyncExternalStore(subscribe, getSnapshot, getServerSnapshot);

  useEffect(() => {
    if (!key) return;
    void settingsCache.load(key, () => workspaceService.getSettings(tenantId)).catch(() => {
      // Keep cached settings or the caller's fallback on a failed read.
    });
  }, [key, tenantId]);

  return {
    tenantId,
    settings,
    enableCompanies: settings?.enableCompanies ?? DEFAULT_FLAGS.enableCompanies,
    showAttribution: settings?.showAttribution ?? DEFAULT_FLAGS.showAttribution,
  };
}

