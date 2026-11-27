import type { TeammateStatus } from "./teammates.types";

export function StatusBadge({
  status,
  interactive = false,
}: {
  status: TeammateStatus;
  interactive?: boolean;
}) {
  const config: Record<TeammateStatus, string> = {
    Active: "border-emerald-500/30 bg-emerald-500/10 text-emerald-400",
    Suspended: "border-amber-500/30 bg-amber-500/10 text-amber-400",
    Inactive: "border-slate-600/40 bg-slate-700/20 text-slate-400",
    Invited: "border-sky-500/30 bg-sky-500/10 text-sky-400",
  };

  return (
    <span
      className={[
        "inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 text-xs font-semibold",
        config[status],
      ].join(" ")}
    >
      <span
        className={[
          "h-1.5 w-1.5 rounded-full",
          status === "Active"
            ? "bg-emerald-400"
            : status === "Suspended"
              ? "bg-amber-400"
              : status === "Invited"
                ? "bg-sky-400"
                : "bg-slate-500",
        ].join(" ")}
      />
      {status}
      {interactive && (
        <svg
          fill="none"
          viewBox="0 0 24 24"
          stroke="currentColor"
          className="h-3 w-3 opacity-80"
        >
          <path
            strokeLinecap="round"
            strokeLinejoin="round"
            strokeWidth={2.5}
            d="M19 9l-7 7-7-7"
          />
        </svg>
      )}
    </span>
  );
}
