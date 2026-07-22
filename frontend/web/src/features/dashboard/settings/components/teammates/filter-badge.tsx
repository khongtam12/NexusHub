import type { ReactNode } from "react";

interface FilterBadgeProps {
  icon: ReactNode;
  label: string;
}

export function FilterBadge({ icon, label }: FilterBadgeProps) {
  return (
    <button
      type="button"
      className="flex items-center gap-1.5 rounded-xl border border-white/8 bg-white/5 px-3 py-1.5 text-xs font-medium text-slate-300 hover:bg-white/8 hover:text-white transition"
    >
      <span className="text-slate-500">{icon}</span>
      {label}
    </button>
  );
}
