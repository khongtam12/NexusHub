"use client";

import { useEffect } from "react";

import { authService } from "@/services/auth.service";
import { useAuthStore } from "@/stores/auth-store";

const FOCUS_REFRESH_INTERVAL_MS = 30_000;
const DENIED_REFRESH_INTERVAL_MS = 2_000;

export function AuthBootstrap() {
  const initialized = useAuthStore((state) => state.initialized);
  const setLoading = useAuthStore((state) => state.setLoading);
  const setInitialized = useAuthStore((state) => state.setInitialized);
  const clearUser = useAuthStore((state) => state.clearUser);
  const setError = useAuthStore((state) => state.setError);

  useEffect(() => {
    if (initialized) return;

    let active = true;
    const controller = new AbortController();
    const isDashboard = /^\/dashboard(?:\/|$)/.test(window.location.pathname);

    const bootstrap = async () => {
      setLoading(true);
      setError(null);

      try {
        const user = await authService.getCurrentUser({
          allowCachedOnError: !isDashboard,
          signal: controller.signal,
        });
        if (!active) return;

        if (user) {
          if (isDashboard) {
            // /auth/me resolves role, member ID and permissions for this tenant.
            if (user.lastActiveTenantId) {
              localStorage.setItem("activeWorkspaceId", user.lastActiveTenantId);
            } else {
              localStorage.removeItem("activeWorkspaceId");
            }
          }
          return;
        }

        clearUser();
      } catch {
        if (active) setError("Couldn't verify your workspace session. Please try again.");
      } finally {
        if (active) {
          setLoading(false);
          setInitialized(true);
        }
      }
    };

    void bootstrap();

    return () => {
      active = false;
      controller.abort();
    };
  }, [initialized, setLoading, setInitialized, clearUser, setError]);

  useEffect(() => {
    if (!initialized) return;

    let lastRefreshAt = -Infinity;
    let pending: AbortController | null = null;
    const refreshPermissions = (minInterval: number) => {
      if (!useAuthStore.getState().isAuthenticated || pending) return;
      const now = Date.now();
      if (now - lastRefreshAt < minInterval) return;
      lastRefreshAt = now;
      const controller = new AbortController();
      pending = controller;
      void authService.getCurrentUser({ signal: controller.signal }).finally(() => {
        if (pending === controller) pending = null;
      });
    };
    const onDenied = () => refreshPermissions(DENIED_REFRESH_INTERVAL_MS);
    const onFocus = () => {
      if (document.visibilityState === "visible") refreshPermissions(FOCUS_REFRESH_INTERVAL_MS);
    };
    const cancelRefresh = () => {
      pending?.abort();
      pending = null;
      lastRefreshAt = -Infinity;
    };

    window.addEventListener("permissions-stale", onDenied);
    window.addEventListener("focus", onFocus);
    window.addEventListener("workspace-changed", cancelRefresh);
    document.addEventListener("visibilitychange", onFocus);
    return () => {
      window.removeEventListener("permissions-stale", onDenied);
      window.removeEventListener("focus", onFocus);
      window.removeEventListener("workspace-changed", cancelRefresh);
      document.removeEventListener("visibilitychange", onFocus);
      cancelRefresh();
    };
  }, [initialized]);

  return null;
}
