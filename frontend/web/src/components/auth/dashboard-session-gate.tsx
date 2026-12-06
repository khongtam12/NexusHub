"use client";

import { useEffect, type ReactNode } from "react";
import { useAuthStore } from "@/stores/auth-store";

export function DashboardSessionGate({ children }: { children: ReactNode }) {
  const initialized = useAuthStore((state) => state.initialized);
  const error = useAuthStore((state) => state.error);

  useEffect(() => {
    if (!initialized) return;

    // The workspace selection is shared across tabs. Bootstrap the new
    // identity there too, rather than keeping the previous tenant's page.
    const onStorage = (event: StorageEvent) => {
      if (
        event.storageArea === localStorage &&
        event.key === "activeWorkspaceId" &&
        event.newValue &&
        event.newValue !== useAuthStore.getState().user?.lastActiveTenantId
      ) {
        window.location.replace("/dashboard");
      }
    };
    window.addEventListener("storage", onStorage);
    return () => window.removeEventListener("storage", onStorage);
  }, [initialized]);

  if (initialized && !error) return <>{children}</>;

  return (
    <div className="grid min-h-screen place-content-center gap-3 bg-[#090a0d] p-6 text-center text-sm text-slate-200">
      {error ? (
        <>
          <p role="alert">{error}</p>
          <button type="button" onClick={() => window.location.reload()} className="underline">
            Try again
          </button>
        </>
      ) : (
        <p role="status">Loading workspace…</p>
      )}
    </div>
  );
}
