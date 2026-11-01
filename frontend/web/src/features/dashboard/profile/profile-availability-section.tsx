"use client";

import { useEffect } from "react";
import Link from "next/link";
import { Switch } from "antd";
import { useAgentAvailabilityStore } from "@/stores/agent-availability-store";

const REFRESH_MS = 60 * 1000;

const STATUS_COPY = {
  ONLINE: {
    label: "Online",
    dot: "bg-emerald-400",
    text: "You're receiving new conversations.",
  },
  AWAY: {
    label: "Away",
    dot: "bg-amber-400",
    text: "You won't be auto-assigned new conversations. Turn off Away to receive them again.",
  },
  OFFLINE: {
    label: "Offline",
    dot: "bg-slate-500",
    text: "Open the Inbox to start receiving new conversations.",
  },
} as const;

export function ProfileAvailabilitySection() {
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
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-white">Availability</h2>
          <p className="mt-1 text-sm text-slate-400">
            Auto-assignment only routes new conversations to teammates who are Online in this workspace.
          </p>
        </div>
        <label className="flex items-center gap-2 text-sm text-slate-300">
          Away
          <Switch
            checked={status === "AWAY"}
            loading={updating}
            disabled={status === null}
            onChange={(checked) => setAway(checked)}
          />
        </label>
      </div>

      <div className="mt-5">
        {copy ? (
          <div className="flex items-start gap-3 rounded-lg border border-white/5 bg-white/[0.02] p-4">
            <span className={`mt-1.5 h-2.5 w-2.5 shrink-0 rounded-full ${copy.dot}`} />
            <div className="space-y-1">
              <div className="text-sm font-semibold text-white">{copy.label}</div>
              <p className="text-sm text-slate-400">
                {status === "AWAY" && awayBecauseIdle
                  ? "You were set to Away after 15 minutes of inactivity. You'll be back Online as soon as you're active."
                  : copy.text}
              </p>
              {status === "OFFLINE" && (
                <Link href="/dashboard/inbox" className="inline-block pt-1 text-sm font-medium text-sky-400 hover:text-sky-300">
                  Open Inbox
                </Link>
              )}
            </div>
          </div>
        ) : failed ? (
          <p className="text-sm text-slate-400">Couldn&apos;t load your availability.</p>
        ) : (
          <p className="text-sm text-slate-500">Loading...</p>
        )}
        {copy && failed && (
          <p className="mt-2 text-xs text-amber-300">Couldn&apos;t update your availability. Try again.</p>
        )}
      </div>
    </section>
  );
}
