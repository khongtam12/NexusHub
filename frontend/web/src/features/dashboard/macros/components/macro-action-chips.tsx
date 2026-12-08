"use client";

import type { MacroAction } from "@/services/macro.service";
import { actionKey } from "../utils/macro-actions";

interface MacroActionChipsProps {
  actions: MacroAction[];
  describe: (action: MacroAction) => string;
  onRemove: (key: string) => void;
  className?: string;
}

/** Action của macro sẽ chạy sau khi gửi tin; agent bỏ từng action được. */
export function MacroActionChips({ actions, describe, onRemove, className = "" }: MacroActionChipsProps) {
  if (actions.length === 0) return null;
  return (
    <div className={`flex flex-wrap items-center gap-1.5 ${className}`}>
      <span className="text-[10px] font-semibold uppercase tracking-wider text-slate-500">After sending</span>
      {actions.map((action) => {
        const key = actionKey(action);
        return (
          <span
            key={key}
            className="inline-flex items-center gap-1 rounded-md border border-violet-500/30 bg-violet-500/10 px-2 py-0.5 text-[11px] text-violet-200"
          >
            {describe(action)}
            <button
              type="button"
              onClick={() => onRemove(key)}
              className="ml-0.5 text-violet-300/70 hover:text-red-300"
              title="Remove this action"
              aria-label={`Remove action: ${describe(action)}`}
            >
              ✕
            </button>
          </span>
        );
      })}
    </div>
  );
}
