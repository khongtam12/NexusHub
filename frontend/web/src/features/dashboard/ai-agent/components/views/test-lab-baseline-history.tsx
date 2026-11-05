"use client";

import { useCallback, useState } from "react";
import { ArrowRight, History, RefreshCw, X } from "lucide-react";
import { toast } from "sonner";
import { Avatar } from "@/components/ui/avatar";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { membershipService, type Teammate } from "@/services/membership.service";
import {
  finAiTestLabService,
  type GoldenSuiteBaselineAudit,
} from "@/services/fin-ai-test-lab.service";

function shortId(value?: string | null) {
  return value ? value.slice(0, 8) : "Unknown";
}

export function BaselineHistoryLedger() {
  const tenantId = useActiveWorkspace();
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<GoldenSuiteBaselineAudit[]>([]);
  const [actors, setActors] = useState<Record<string, Teammate>>({});
  const [loading, setLoading] = useState(false);
  const [loaded, setLoaded] = useState(false);

  const loadHistory = useCallback(async () => {
    setLoading(true);
    try {
      const history = await finAiTestLabService.goldenBaselineHistory();
      setItems(history);
      if (tenantId) {
        try {
          const teammates = await membershipService.resolveTeammates(
            tenantId,
            history.map((item) => item.changedBy),
          );
          const resolved: Record<string, Teammate> = {};
          teammates.forEach((teammate) => {
            [teammate.id, teammate.agentId, teammate.userId].filter(Boolean).forEach((id) => {
              resolved[id as string] = teammate;
            });
          });
          setActors(resolved);
        } catch {
          setActors({});
        }
      }
      setLoaded(true);
    } catch {
      toast.error("Could not load quality standard history.");
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  return (
    <>
      <button
        type="button"
        onClick={() => {
          setOpen(true);
          if (!loaded) void loadHistory();
        }}
        className="inline-flex h-7 items-center gap-1.5 rounded-md border border-[#343D4C] px-2 text-[10px] font-medium text-[#B5BBC5] hover:border-[#596273] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]"
      >
        <History className="h-3 w-3" /> View history
      </button>

      {open && (
        <div className="fixed inset-0 z-50 flex justify-end bg-black/60" role="dialog" aria-modal="true" aria-labelledby="baseline-history-title">
          <button className="min-w-0 flex-1 cursor-default" aria-label="Close quality standard history" onClick={() => setOpen(false)} />
          <aside className="flex h-full w-full max-w-lg flex-col border-l border-[#343D4C] bg-[#10141B] shadow-2xl">
            <header className="flex items-start justify-between gap-4 border-b border-[#242A35] px-5 py-5">
              <div>
                <h2 id="baseline-history-title" className="text-base font-semibold text-[#F5F6F8]">Quality standard history</h2>
                <p className="mt-1 max-w-sm text-xs leading-5 text-[#8B93A1]">
                  Owner approvals that changed the standard used before release. Latest 50 changes are shown.
                </p>
              </div>
              <button type="button" onClick={() => setOpen(false)} className="rounded-md p-1.5 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#8582EA]" aria-label="Close">
                <X className="h-4 w-4" />
              </button>
            </header>

            <div className="flex items-center justify-between border-b border-[#242A35] px-5 py-3">
              <span className="text-[11px] text-[#8B93A1]">{items.length} recorded change{items.length === 1 ? "" : "s"}</span>
              <button type="button" onClick={() => void loadHistory()} disabled={loading} className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#B8B6FF] disabled:opacity-50">
                <RefreshCw className={`h-3 w-3 ${loading ? "animate-spin" : ""}`} /> Refresh
              </button>
            </div>

            <div className="min-h-0 flex-1 overflow-y-auto px-5 py-5">
              {loading && items.length === 0 ? (
                <p className="py-12 text-center text-xs text-[#8B93A1]">Loading quality standard history…</p>
              ) : items.length === 0 ? (
                <div className="border-l-2 border-[#343D4C] py-2 pl-4">
                  <p className="text-sm font-medium text-[#F5F6F8]">No quality standard has been approved</p>
                  <p className="mt-1 text-xs leading-5 text-[#8B93A1]">A history entry appears after an Owner approves the first successful test run.</p>
                </div>
              ) : (
                <ol className="relative ml-1 border-l border-[#343D4C]">
                  {items.map((item, index) => {
                    const replaced = Boolean(item.previousBaselineId);
                    const oldTolerance = item.previousTolerance?.quality_pass_rate;
                    const newTolerance = item.newTolerance.quality_pass_rate;
                    const actor = actors[item.changedBy];
                    const actorName = actor?.name || `Member ${shortId(item.changedBy)}`;
                    return (
                      <li key={item.id} className="relative pb-7 pl-6 last:pb-1">
                        <span className={`absolute -left-[5px] top-1 h-2.5 w-2.5 rounded-full border-2 border-[#10141B] ${index === 0 ? "bg-[#8582EA]" : "bg-[#596273]"}`} />
                        <div className="flex flex-wrap items-start justify-between gap-2">
                          <div>
                            <p className="text-xs font-semibold text-[#F5F6F8]">{replaced ? "Quality standard replaced" : "Initial quality standard approved"}</p>
                            <p className="mt-1 text-[10px] text-[#8B93A1]">{new Date(item.changedAt).toLocaleString("vi-VN")}</p>
                          </div>
                          {index === 0 && <span className="rounded border border-[#8582EA]/30 bg-[#8582EA]/10 px-1.5 py-0.5 text-[9px] font-semibold text-[#B8B6FF]">LATEST</span>}
                        </div>
                        <div className="mt-3 flex items-center gap-2" title={`Actor ID: ${item.changedBy}`}>
                          <Avatar src={actor?.avatarUrl} name={actorName} seed={actor?.agentId || actor?.userId || item.changedBy} size={28} className="border border-[#343D4C]" />
                          <div className="min-w-0">
                            <p className="truncate text-xs font-medium text-[#D6DAE1]">{actorName}</p>
                            <p className="truncate text-[9px] text-[#6F7887]">{actor?.email || `ID ${shortId(item.changedBy)}`}</p>
                          </div>
                        </div>
                        <div className="mt-3 flex items-center gap-2 text-[10px] text-[#B5BBC5]">
                          {replaced && <><span className="rounded bg-[#191E28] px-2 py-1">Run {shortId(item.previousRunId)}</span><ArrowRight className="h-3 w-3 text-[#596273]" /></>}
                          <span className="rounded bg-[#191E28] px-2 py-1">Run {shortId(item.newRunId)}</span>
                        </div>
                        <p className="mt-3 text-xs leading-5 text-[#D6DAE1]">{item.reason || (replaced ? "No replacement reason was recorded." : "First approved quality standard.")}</p>
                        <p className="mt-2 text-[10px] text-[#8B93A1]">
                          Accepted quality drop: {oldTolerance == null ? "—" : `${(oldTolerance * 100).toFixed(1)}%`}
                          <span className="px-1.5">→</span>{(newTolerance * 100).toFixed(1)}%
                        </p>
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
