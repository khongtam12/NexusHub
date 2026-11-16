"use client";

import { useState, useEffect } from "react";
import { useAuthStore } from "@/stores/auth-store";

/**
 * Custom Hook toàn cục giúp tất cả các trang/component tự động cập nhật
 * và reload dữ liệu ngay lập tức khi người dùng chuyển đổi Workspace (Tenant)
 */
export function useActiveWorkspace(): string {
  const lastActiveTenantId = useAuthStore(
    (state) => state.user?.lastActiveTenantId,
  );

  const [activeWorkspaceId, setActiveWorkspaceId] = useState<string>(() => {
    if (typeof window !== "undefined") {
      return (
        localStorage.getItem("activeWorkspaceId") || lastActiveTenantId || ""
      );
    }
    return lastActiveTenantId || "";
  });

  useEffect(() => {
    const syncWorkspace = () => {
      const storedId =
        localStorage.getItem("activeWorkspaceId") ||
        useAuthStore.getState().user?.lastActiveTenantId ||
        "";

      if (storedId !== activeWorkspaceId) {
        setActiveWorkspaceId(storedId);
      }
    };

    syncWorkspace();
    window.addEventListener("workspace-changed", syncWorkspace);
    window.addEventListener("storage", syncWorkspace);
    return () => {
      window.removeEventListener("workspace-changed", syncWorkspace);
      window.removeEventListener("storage", syncWorkspace);
    };
  }, [activeWorkspaceId, lastActiveTenantId]);

  return activeWorkspaceId;
}
