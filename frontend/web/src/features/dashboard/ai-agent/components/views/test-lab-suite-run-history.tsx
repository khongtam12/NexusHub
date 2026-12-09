"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatWorkspaceTimestamp } from "@/utils/workspace-time";
import { useCallback, useState } from "react";
import { AlertTriangle, CheckCircle2, Clock3, History, RefreshCw, X } from "lucide-react";
import { toast } from "sonner";
import {
  finAiTestLabService,
  type GoldenSuiteRun,
} from "@/services/fin-ai-test-lab.service";

function runTone(run: GoldenSuiteRun) {
  if (run.status === "COMPLETED" && run.gate.passed) {
    return {
      label: "Checks passed",
      Icon: CheckCircle2,
      className: "border-emerald-500/25 bg-emerald-500/10 text-emerald-300",
    };
  }
  if (run.status === "PENDING" || run.status === "RUNNING") {
    return {
      label: run.status === "PENDING" ? "Waiting" : "Running",
      Icon: Clock3,
      className: "border-sky-500/25 bg-sky-500/10 text-sky-300",
    };
  }
  return {
    label: run.status === "CANCELLED" ? "Cancelled" : "Needs review",
    Icon: AlertTriangle,
    className: "border-amber-500/25 bg-amber-500/10 text-amber-300",
  };
}

export function GoldenSuiteRunHistory({ baselineRunId }: { baselineRunId?: string | null }) {
  const timezone = useWorkspaceTimezone();
  const [open, setOpen] = useState(false);
  const [runs, setRuns] = useState<GoldenSuiteRun[]>([]);
  const [loading, setLoading] = useState(false);
  const [loaded, setLoaded] = useState(false);

  const load = useCallback(async () => {
    setLoading(true);
    try {
      setRuns(await finAiTestLabService.goldenSuiteRunHistory(20));
      setLoaded(true);
    } catch {
      toast.error("Could not load test run history.");
    } finally {
      setLoading(false);
    }
  }, []);

  return (
    <>
      <button
        type="button"
        onClick={() => {
          setOpen(true);
          if (!loaded) void load();
        }}
        className="inline-flex h-7 items-center gap-1.5 rounded-md border border-[#343D4C] px-2 text-[10px] font-medium text-[#B5BBC5] hover:border-[#596273] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
      >
        <History className="h-3 w-3" /> Test run history
      </button>

      {open && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/60" role="dialog" aria-modal="true" aria-labelledby="test-run-history-title">
          <button className="min-w-0 flex-1 cursor-default" aria-label="Close test run history" onClick={() => setOpen(false)} />
          <aside className="flex h-full w-full max-w-lg flex-col border-l border-[#343D4C] bg-[#10141B] shadow-2xl">
            <header className="flex items-start justify-between gap-4 border-b border-[#242A35] px-5 py-5">
              <div>
                <h2 id="test-run-history-title" className="text-base font-semibold text-[#F5F6F8]">Test run history</h2>
                <p className="mt-1 max-w-sm text-xs leading-5 text-[#8B93A1]">
                  Recent checks of saved questions. Quality standard approvals are recorded separately.
                </p>
              </div>
              <button type="button" onClick={() => setOpen(false)} className="rounded-md p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]" aria-label="Close">
                <X className="h-4 w-4" />
              </button>
            </header>

            <div className="flex items-center justify-between border-b border-[#242A35] px-5 py-3">
              <span className="text-[11px] text-[#8B93A1]">Latest {runs.length} run{runs.length === 1 ? "" : "s"}</span>
              <button type="button" onClick={() => void load()} disabled={loading} className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#B8B6FF] disabled:opacity-50">
                <RefreshCw className={`h-3 w-3 ${loading ? "animate-spin" : ""}`} /> Refresh
              </button>
            </div>

            <div className="min-h-0 flex-1 overflow-y-auto p-5">
              {loading && runs.length === 0 ? (
                <p className="py-12 text-center text-xs text-[#8B93A1]">Loading test run history…</p>
              ) : runs.length === 0 ? (
                <div className="rounded-lg border border-dashed border-[#343D4C] p-6 text-center">
                  <p className="text-sm font-medium text-[#F5F6F8]">No test run yet</p>
                  <p className="mt-1 text-xs leading-5 text-[#8B93A1]">Run the ready questions to create the first history entry.</p>
                </div>
              ) : (
                <ol className="space-y-3">
                  {runs.map((run, index) => {
                    const tone = runTone(run);
                    const isBaseline = baselineRunId === run.id;
                    const releaseResults = run.results.filter((item) => item.severity !== "EXPERIMENTAL");
                    const releasePassed = releaseResults.filter((item) => item.status === "PASSED").length;
                    return (
                      <li key={run.id} className="rounded-xl border border-[#2B323E] bg-[#141820] p-4">
                        <div className="flex flex-wrap items-start justify-between gap-3">
                          <div>
                            <p className="text-xs font-semibold text-[#F5F6F8]">{index === 0 ? "Latest test run" : "Saved question check"}</p>
                            <p className="mt-1 text-[10px] text-[#8B93A1]">{formatWorkspaceTimestamp(run.createdAt, timezone, "vi-VN")}</p>
                          </div>
                          <div className="flex flex-wrap gap-1.5">
                            {isBaseline && <span className="rounded border border-[#8582EA]/30 bg-[#8582EA]/10 px-1.5 py-1 text-[9px] font-semibold text-[#B8B6FF]">QUALITY STANDARD</span>}
                            <span className={`inline-flex items-center gap-1 rounded border px-1.5 py-1 text-[9px] font-semibold ${tone.className}`}>
                              <tone.Icon className="h-3 w-3" /> {tone.label}
                            </span>
                          </div>
                        </div>
                        <div className="mt-4 grid grid-cols-3 gap-3 border-t border-[#242A35] pt-3 text-center">
                          <div><p className="text-sm font-semibold text-[#F5F6F8]">{releasePassed}/{releaseResults.length}</p><p className="text-[9px] text-[#697386]">Required passed</p></div>
                          <div><p className="text-sm font-semibold text-[#F5F6F8]">{Math.round(run.gate.quality_pass_rate * 100)}%</p><p className="text-[9px] text-[#697386]">Standard quality</p></div>
                          <div><p className="text-sm font-semibold text-[#F5F6F8]">{run.gate.critical_passed}/{run.gate.critical_total}</p><p className="text-[9px] text-[#697386]">Must pass</p></div>
                        </div>
                      </li>
                    );
                  })}
                </ol>
              )}
            </div>
          </aside>
        </div>
      )}
    </>
  );
}
