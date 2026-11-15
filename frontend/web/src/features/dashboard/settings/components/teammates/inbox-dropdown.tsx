"use client";

import { TeamInboxItem, conversationService } from "@/services/conversation.service";
import { useAuthStore } from "@/stores/auth-store";
import { useState, useRef, useEffect, useCallback } from "react";

interface InboxDropdownProps {
  id: string;
  selected: string[];
  onChange: (val: string[]) => void;
}

export function InboxDropdown({ id, selected, onChange }: InboxDropdownProps) {
  const user = useAuthStore(state => state.user);
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  const [inboxOption, setInboxOptions] = useState<TeamInboxItem[]>([]);
  const [isLoading, setIsLoading] = useState(false);
  const [loadError, setLoadError] = useState(false);

  const fetchInboxOptions = useCallback(async () => {
    const tenantId = user?.lastActiveTenantId || (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");
    if (!tenantId) return;
    setIsLoading(true);
    setLoadError(false);
    try {
      const response = await conversationService.getInboxesByTenant(tenantId);
      setInboxOptions(Array.isArray(response) ? response : []);
    } catch (error) {
      console.error("Failed to fetch team inboxes:", error);
      setInboxOptions([]);
      setLoadError(true);
    } finally {
      setIsLoading(false);
    }
  }, [user?.lastActiveTenantId]);

  useEffect(() => {
    const timer = window.setTimeout(() => void fetchInboxOptions(), 0);
    return () => window.clearTimeout(timer);
  }, [fetchInboxOptions]);

  useEffect(() => {
    const handler = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as Node)) {
        setOpen(false);
      }
    };
    document.addEventListener("mousedown", handler);
    return () => document.removeEventListener("mousedown", handler);
  }, []);

  const toggle = (optId: string) => {
    onChange(
      selected.includes(optId)
        ? selected.filter((s) => s !== optId)
        : [...selected, optId]
    );
  };

  const label =
    selected.length === 0
      ? "Select inboxes"
      : selected
        .map((s) => inboxOption.find((o) => o.id === s)?.name)
        .filter(Boolean)
        .join(", ");

  return (
    <div ref={ref} className="relative inline-block">
      <button
        type="button"
        id={id}
        onClick={() => setOpen((o) => !o)}
        className="flex items-center gap-2 rounded-xl border border-white/10 bg-[#1a1c24] px-4 py-2 text-sm text-slate-200 hover:bg-white/5 transition"
      >
        <span className="max-w-[160px] truncate">{label}</span>
        <svg
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          className={[
            "h-4 w-4 text-slate-500 transition-transform duration-150",
            open ? "rotate-180" : "",
          ].join(" ")}
        >
          <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
        </svg>
      </button>

      {open && (
        <div className="absolute left-0 top-full z-50 mt-1.5 w-48 rounded-xl border border-white/10 bg-[#16181f] py-1.5 shadow-[0_20px_50px_rgba(0,0,0,0.6)]">
          {isLoading && (
            <div className="px-4 py-3 text-xs text-slate-400">Loading inboxes…</div>
          )}
          {!isLoading && loadError && (
            <div className="space-y-2 px-3 py-2.5">
              <p className="text-xs leading-5 text-rose-300">Could not load inboxes.</p>
              <button
                type="button"
                onClick={() => void fetchInboxOptions()}
                className="text-xs font-semibold text-white underline decoration-white/30 underline-offset-4 hover:decoration-white"
              >
                Try again
              </button>
            </div>
          )}
          {!isLoading && !loadError && inboxOption.length === 0 && (
            <div className="px-4 py-3 text-xs leading-5 text-slate-400">
              No team inboxes are available.
            </div>
          )}
          {!isLoading && !loadError && inboxOption.map((opt) => {
            const isChecked = selected.includes(opt.id);
            return (
              <button
                key={opt.id}
                type="button"
                onClick={() => toggle(opt.id)}
                className="flex w-full items-center gap-3 px-4 py-2 text-left text-sm text-slate-300 hover:bg-white/5 transition"
              >
                <span
                  className={[
                    "flex h-4 w-4 shrink-0 items-center justify-center rounded border transition",
                    isChecked
                      ? "border-orange-500 bg-orange-500 text-white"
                      : "border-slate-700 bg-transparent",
                  ].join(" ")}
                >
                  {isChecked && (
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={3.5} className="h-2.5 w-2.5">
                      <polyline points="20 6 9 17 4 12" />
                    </svg>
                  )}
                </span>
                {opt.name}
              </button>
            );
          })}
        </div>
      )}
    </div>
  );
}
