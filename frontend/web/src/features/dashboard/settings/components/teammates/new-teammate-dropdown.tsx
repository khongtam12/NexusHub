"use client";

import { useState, useRef, useEffect } from "react";
import { useRouter } from "next/navigation";
import { LockOutlined } from "@ant-design/icons";

export function NewTeammateDropdown({
  canInvite = true,
  onLimitReached,
  onImportCsv,
  blockedLabel,
}: {
  canInvite?: boolean;
  onLimitReached?: () => void;
  onImportCsv?: () => void;
  blockedLabel?: string;
}) {
  const router = useRouter();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener("mousedown", handler);
    return () => document.removeEventListener("mousedown", handler);
  }, []);

  const handleInvite = () => {
    setOpen(false);
    if (!canInvite) {
      onLimitReached?.();
      return;
    }
    router.push("/dashboard/settings/teammates/invite");
  };

  return (
    <div ref={ref} className="relative">
      <button
        type="button"
        onClick={() => setOpen((o) => !o)}
        className="flex items-center gap-2 rounded-xl bg-white px-4 py-1.5 text-sm font-semibold text-black shadow hover:bg-slate-100 transition"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2.5} className="h-4 w-4">
          <line x1="12" y1="5" x2="12" y2="19" />
          <line x1="5" y1="12" x2="19" y2="12" />
        </svg>
        New teammate
        {!canInvite && !blockedLabel && <LockOutlined className="text-[11px] text-slate-600" />}
        <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3.5 w-3.5">
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute right-0 top-full z-50 mt-1.5 w-52 rounded-xl border border-white/10 bg-[#16181f] py-1.5 shadow-[0_20px_60px_rgba(0,0,0,0.6)]">
          <button
            type="button"
            onClick={handleInvite}
            className="flex w-full items-center justify-between gap-2 px-4 py-2.5 text-left text-sm text-slate-300 hover:bg-white/5 hover:text-white transition"
          >
            <span className="flex items-center gap-3">
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 text-slate-500">
                <line x1="12" y1="5" x2="12" y2="19" />
                <line x1="5" y1="12" x2="19" y2="12" />
              </svg>
              {canInvite ? "Add new teammate" : (blockedLabel || "Add new teammate")}
            </span>
            {!canInvite && !blockedLabel && <LockOutlined className="text-xs text-slate-400" />}
          </button>
          <button
            type="button"
            onClick={() => {
              setOpen(false);
              if (!canInvite) {
                onLimitReached?.();
                return;
              }
              onImportCsv?.();
            }}
            className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-sm text-slate-300 hover:bg-white/5 hover:text-white transition"
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 text-slate-500">
              <path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4" />
              <polyline points="17 8 12 3 7 8" />
              <line x1="12" y1="3" x2="12" y2="15" />
            </svg>
            Import teammates
          </button>
        </div>
      )}
    </div>
  );
}
