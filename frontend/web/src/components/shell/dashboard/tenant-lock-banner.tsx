"use client";

import { useEffect, useState } from "react";

/**
 * Banner báo workspace hiện tại đang bị khoá/xoá bởi admin (P2 frontend). Lắng sự kiện
 * "tenant-locked" (phát từ services/api.ts khi bất kỳ request nào ăn 403 TENANT_LOCKED từ
 * gateway) và "workspace-changed" (phát từ dashboard-sidebar.tsx khi đổi workspace — chuyển
 * sang workspace khác thì banner cũ không còn lý do để giữ).
 */
export function TenantLockBanner() {
  const [locked, setLocked] = useState(false);
  const [dismissed, setDismissed] = useState(false);

  useEffect(() => {
    const handleLocked = () => {
      setLocked(true);
      setDismissed(false);
    };
    const handleWorkspaceChanged = () => {
      setLocked(false);
      setDismissed(false);
    };

    window.addEventListener("tenant-locked", handleLocked);
    window.addEventListener("workspace-changed", handleWorkspaceChanged);
    return () => {
      window.removeEventListener("tenant-locked", handleLocked);
      window.removeEventListener("workspace-changed", handleWorkspaceChanged);
    };
  }, []);

  if (!locked || dismissed) return null;

  return (
    <div className="flex items-center justify-between gap-4 rounded-[22px] border border-red-500/30 bg-red-950/40 px-5 py-4 text-sm text-red-100 shadow-[0_20px_40px_rgba(0,0,0,0.28)]">
      <div className="max-w-4xl leading-6">
        <span className="font-semibold text-red-200">This workspace has been locked.</span>{" "}
        Most actions are unavailable until it&apos;s restored by an administrator.
      </div>
      <button
        type="button"
        onClick={() => setDismissed(true)}
        className="shrink-0 rounded-full px-3 py-1 text-xs font-semibold text-red-200 hover:bg-red-500/10"
      >
        Dismiss
      </button>
    </div>
  );
}
