"use client";

import { useEffect } from "react";
import Link from "next/link";
import { ThunderboltOutlined } from "@ant-design/icons";
import { useAgentAvailabilityStore } from "@/stores/agent-availability-store";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";

const REFRESH_MS = 60 * 1000;

const STATUS_COPY = {
  ONLINE: {
    label: "Online",
    dot: "bg-emerald-400",
    text: "You are actively receiving newly assigned conversations.",
  },
  AWAY: {
    label: "Away",
    dot: "bg-amber-400",
    text: "You won't be auto-assigned new conversations. Turn off Away mode to start receiving them again.",
  },
  OFFLINE: {
    label: "Offline",
    dot: "bg-slate-500",
    text: "You are not connected to the real-time inbox. Open Inbox to start receiving new conversations.",
  },
} as const;

export function ProfileAvailabilitySection() {
  const { can } = usePermissions();
  const canChangeStatus = can(PERMISSIONS.settings.status);
  const status = useAgentAvailabilityStore((state) => state.status);
  const awayBecauseIdle = useAgentAvailabilityStore((state) => state.awayBecauseIdle);
  const updating = useAgentAvailabilityStore((state) => state.updating);
  const failed = useAgentAvailabilityStore((state) => state.failed);
  const setAway = useAgentAvailabilityStore((state) => state.setAway);

  useEffect(() => {
    const timer = setInterval(() => useAgentAvailabilityStore.getState().refresh(), REFRESH_MS);
    return () => clearInterval(timer);
  }, []);

  const copy = status ? STATUS_COPY[status] : null;

  return (
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <ThunderboltOutlined className="text-xs text-white" />
            <h2 className="text-sm font-bold text-white tracking-tight">Availability</h2>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Auto-assignment routes incoming conversations only to teammates who are Online in this workspace.
          </p>
        </div>

        <div className="flex items-center gap-2.5" title={!canChangeStatus ? "You do not have permission to change status" : undefined}>
          <span className="text-xs font-medium text-slate-300">Away mode</span>
          <button
            type="button"
            role="switch"
            aria-checked={status === "AWAY"}
            disabled={!canChangeStatus || status === null || updating}
            onClick={() => canChangeStatus && setAway(status !== "AWAY")}
            className={`relative inline-flex h-5 w-9 shrink-0 cursor-pointer rounded-full border-2 border-transparent transition-colors duration-200 focus:outline-none disabled:cursor-not-allowed disabled:opacity-40 ${
              status === "AWAY" ? "bg-amber-600/80" : "bg-slate-700/60"
            }`}
          >
            <span
              className={`inline-block h-4 w-4 rounded-full bg-white shadow transition duration-200 ${
                status === "AWAY" ? "translate-x-4" : "translate-x-0"
              }`}
            />
          </button>
        </div>
      </div>

      <div>
        {copy ? (
          <div className="flex items-start gap-3.5 rounded-xl border border-white/5 bg-[#0d0e12] p-4">
            <span className="relative mt-1 flex h-3 w-3 shrink-0">
              {status === "ONLINE" && (
                <span className="absolute inline-flex h-full w-full rounded-full bg-emerald-400 opacity-75 animate-ping" />
              )}
              <span className={`relative inline-flex h-3 w-3 rounded-full ${copy.dot}`} />
            </span>
            <div className="space-y-1 min-w-0">
              <div className="flex items-center gap-2">
                <span className="text-xs md:text-sm font-bold text-white">{copy.label}</span>
                <span
                  className={`rounded-md px-1.5 py-0.5 text-[10px] font-medium border ${
                    status === "ONLINE"
                      ? "bg-emerald-500/10 text-emerald-300 border-emerald-500/20"
                      : status === "AWAY"
                      ? "bg-amber-500/10 text-amber-300 border-amber-500/20"
                      : "bg-slate-500/10 text-slate-400 border-white/5"
                  }`}
                >
                  {status === "ONLINE" ? "Ready for routing" : status === "AWAY" ? "Routing paused" : "Disconnected"}
                </span>
              </div>
              <p className="text-xs text-slate-400 leading-relaxed">
                {status === "AWAY" && awayBecauseIdle
                  ? "You were automatically set to Away after 15 minutes of inactivity. You will be set back to Online as soon as you interact with the app."
                  : copy.text}
              </p>
              {status === "OFFLINE" && (
                <Link
                  href="/dashboard/inbox"
                  className="inline-flex items-center gap-1 pt-1 text-xs font-semibold text-indigo-400 hover:text-indigo-300 transition"
                >
                  Open Inbox to connect &rarr;
                </Link>
              )}
            </div>
          </div>
        ) : failed ? (
          <div className="rounded-xl border border-rose-500/20 bg-rose-500/10 p-3 text-xs text-rose-300">
            Could not load your availability status.
          </div>
        ) : (
          <div className="flex items-center gap-2 py-3 text-xs text-slate-500">
            <div className="h-3.5 w-3.5 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
            <span>Checking availability...</span>
          </div>
        )}
        {copy && failed && (
          <p className="mt-2 text-xs text-amber-400">Could not update your availability. Please try again.</p>
        )}
      </div>
    </section>
  );
}
