import type { TeammateStatus } from "./teammates.types";

export function StatusBadge({ status }: { status: TeammateStatus }) {
  const config: Record<TeammateStatus, string> = {
    Active:   "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
    Inactive: "border-slate-600/40 bg-slate-700/20 text-slate-500",
    Invited:  "border-sky-500/30 bg-sky-500/10 text-sky-400",
  };

  return (
    <span
      className={[
        "inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-semibold",
        config[status],
      ].join(" ")}
    >
      {status}
      <svg fill="none" viewBox="0 0 24 24" stroke="currentColor" className="h-3 w-3">
        <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2.5} d="M19 9l-7 7-7-7" />
      </svg>
    </span>
  );
}
