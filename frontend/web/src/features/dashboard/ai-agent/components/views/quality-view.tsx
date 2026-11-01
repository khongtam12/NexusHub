"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Drawer } from "antd";
import {
  Activity, AlertTriangle, ArrowRight, CheckCircle2, ChevronRight,
  CircleHelp, Clock3, FileSearch, RefreshCw, Route, ShieldCheck, XCircle,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  finAiQualityService,
  type QualityOverview,
  type QualityResponseDetail,
  type QualityResponseItem,
  type QualityReviewVerdict,
  type ReconstructedContext,
} from "@/services/fin-ai-quality.service";

function formatTime(value: string) {
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium", timeStyle: "short" }).format(new Date(value));
}

function statusStyle(status: string) {
  if (status === "DONE") return "border-emerald-500/25 bg-emerald-500/10 text-emerald-300";
  if (status === "HANDOFF_PENDING" || status === "AWAITING_INFO") return "border-amber-500/25 bg-amber-500/10 text-amber-300";
  if (status === "FAILED") return "border-rose-500/25 bg-rose-500/10 text-rose-300";
  return "border-[#343D4C] bg-[#191E28] text-[#B5BBC5]";
}

function statusLabel(status: string) {
  const labels: Record<string, string> = {
    DONE: "Đã trả lời",
    HANDOFF_PENDING: "Đã chuyển nhân viên",
    AWAITING_INFO: "Cần thêm thông tin",
    FAILED: "Xử lý lỗi",
    PROCESSING: "Đang xử lý",
    CANCELLED: "Đã dừng",
  };
  return labels[status] ?? status.replaceAll("_", " ");
}

function MetricCard({ label, value, detail, icon: Icon }: {
  label: string; value: string; detail: string; icon: typeof Activity;
}) {
  return (
    <div className="rounded-xl border border-[#242A35] bg-[#141820] p-5">
      <div className="flex items-center justify-between">
        <span className="text-xs font-medium text-[#8B93A1]">{label}</span>
        <Icon className="h-4 w-4 text-[#DCE6F2]" />
      </div>
      <div className="mt-3 text-2xl font-semibold tracking-tight text-[#F5F6F8]">{value}</div>
      <div className="mt-1 text-[11px] text-[#8B93A1]">{detail}</div>
    </div>
  );
}

function TraceInspector({ traceId, onClose }: { traceId: string; onClose: () => void }) {
  const [detail, setDetail] = useState<QualityResponseDetail | null>(null);
  const [context, setContext] = useState<ReconstructedContext | null>(null);
  const [loading, setLoading] = useState(true);
  const [contextLoading, setContextLoading] = useState(false);
  const [reviewVerdict, setReviewVerdict] = useState<QualityReviewVerdict | null>(null);
  const [reviewNote, setReviewNote] = useState("");
  const [reviewSaving, setReviewSaving] = useState(false);
  const [goldenSaving, setGoldenSaving] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    finAiQualityService.detail(traceId, controller.signal)
      .then((value) => {
        setDetail(value);
        setReviewVerdict(value.review?.verdict ?? null);
        setReviewNote(value.review?.note ?? "");
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          toast.error("Could not load this AI response trace.");
        }
      })
      .finally(() => {
        if (!controller.signal.aborted) {
          setLoading(false);
        }
      });
    return () => controller.abort();
  }, [traceId]);

  const reconstruct = async () => {
    if (!traceId) return;
    setContextLoading(true);
    try { setContext(await finAiQualityService.reconstruct(traceId)); }
    catch { toast.error("Context reconstruction is unavailable for this trace."); }
    finally { setContextLoading(false); }
  };

  const saveReview = async () => {
    if (!reviewVerdict) return;
    setReviewSaving(true);
    try {
      const review = await finAiQualityService.review(traceId, reviewVerdict, reviewNote);
      setDetail((current) => current ? { ...current, review } : current);
      toast.success("Runtime response review saved.");
    } catch { toast.error("The review could not be saved."); }
    finally { setReviewSaving(false); }
  };

  const createGolden = async () => {
    setGoldenSaving(true);
    try {
      const golden = await finAiQualityService.createGoldenDraft(traceId);
      setDetail((current) => current?.review ? {
        ...current, review: { ...current.review, goldenCaseId: golden.id },
      } : current);
      toast.success("Golden Case draft created in Test Lab.");
    } catch { toast.error("Mark this response as correct before creating a Golden Case."); }
    finally { setGoldenSaving(false); }
  };

  return (
    <Drawer
      open onClose={onClose} width={640} title={null}
      styles={{ body: { padding: 0, background: "#0B0D12" }, header: { display: "none" } }}
    >
      <div className="min-h-full text-[#B5BBC5]">
        <header className="sticky top-0 z-10 flex items-start justify-between border-b border-[#242A35] bg-[#0B0D12]/95 p-5 backdrop-blur">
          <div>
            <div className="text-[10px] font-semibold uppercase tracking-[0.18em] text-[#DCE6F2]">Runtime trace</div>
            <h2 className="mt-1 text-lg font-semibold text-[#F5F6F8]">Response inspector</h2>
            <div className="mt-1 font-mono text-[10px] text-[#697386]">{traceId}</div>
          </div>
          <button onClick={onClose} className="rounded-lg border border-[#242A35] p-2 hover:bg-[#191E28]" aria-label="Close inspector">
            <XCircle className="h-4 w-4" />
          </button>
        </header>

        {loading || !detail ? (
          <div className="flex h-64 items-center justify-center gap-2 text-sm text-[#8B93A1]"><RefreshCw className="h-4 w-4 animate-spin" /> Loading trace…</div>
        ) : (
          <div className="space-y-5 p-5">
            <section className="rounded-xl border border-[#242A35] bg-[#141820] p-4">
              <div className="flex flex-wrap items-center gap-2">
                <span className={`rounded-md border px-2 py-1 text-[10px] font-semibold ${statusStyle(detail.status)}`}>{statusLabel(detail.status)}</span>
                <span className="rounded-md border border-[#343D4C] px-2 py-1 text-[10px]">{detail.deploymentMode}</span>
                <span className="text-[11px] text-[#8B93A1]">{formatTime(detail.startedAt)}</span>
              </div>
              <p className="mt-4 text-sm leading-6 text-[#F5F6F8]">{detail.queryPreview}</p>
              <div className="mt-4 grid grid-cols-3 gap-2 text-center">
                <div className="rounded-lg bg-[#0B0D12] p-2"><div className="text-sm text-white">{detail.latencyMs} ms</div><div className="text-[10px] text-[#697386]">Thời gian xử lý</div></div>
                <div className="rounded-lg bg-[#0B0D12] p-2"><div className="text-sm text-white">{detail.citationCount}</div><div className="text-[10px] text-[#697386]">Nguồn tham khảo</div></div>
                <div className="rounded-lg bg-[#0B0D12] p-2"><div className="text-sm text-white">{detail.grounded ? "Có" : "Không"}</div><div className="text-[10px] text-[#697386]">Dựa trên tài liệu</div></div>
              </div>
            </section>

            <section className="rounded-xl border border-[#343D4C] bg-[#10141B] p-4">
              <div className="flex items-start justify-between gap-3">
                <div><h3 className="text-sm font-semibold text-[#F5F6F8]">Human review</h3><p className="mt-1 text-xs leading-5 text-[#8B93A1]">Record whether this response should become trusted evaluation evidence.</p></div>
                {detail.review && <span className="text-[10px] text-[#697386]">Reviewed {formatTime(detail.review.reviewedAt)}</span>}
              </div>
              <div className="mt-4 grid grid-cols-3 gap-2">
                {([
                  ["CORRECT", "Correct", CheckCircle2],
                  ["INCORRECT", "Incorrect", XCircle],
                  ["NEEDS_REVIEW", "Follow up", CircleHelp],
                ] as const).map(([value, label, Icon]) => (
                  <button key={value} onClick={() => setReviewVerdict(value)} className={`flex min-h-16 flex-col items-center justify-center gap-1 rounded-lg border text-xs font-medium transition cursor-pointer ${reviewVerdict === value ? "border-[#DCE6F2]/40 bg-[#191E28] ring-1 ring-[#DCE6F2]/30 text-white font-medium" : "border-[#242A35] bg-[#0B0D12] text-[#8B93A1] hover:border-[#343D4C] hover:text-[#F5F6F8]"}`}>
                    <Icon className="h-4 w-4" />{label}
                  </button>
                ))}
              </div>
              <textarea value={reviewNote} onChange={(event) => setReviewNote(event.target.value)} maxLength={1000} rows={3} placeholder="Add evidence or explain what should change…" className="mt-3 w-full resize-none rounded-lg border border-[#242A35] bg-[#0B0D12] p-3 text-xs leading-5 text-white outline-none hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]" />
              <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
                <button onClick={() => void saveReview()} disabled={!reviewVerdict || reviewSaving} className="rounded-lg bg-[#DCE6F2] px-3 py-2 text-xs font-semibold text-[#0B0D12] disabled:opacity-40 cursor-pointer">{reviewSaving ? "Saving…" : "Save review"}</button>
                {detail.review?.goldenCaseId ? (
                  <span className="text-xs text-emerald-300">Golden Draft created</span>
                ) : (
                  <button onClick={() => void createGolden()} disabled={detail.review?.verdict !== "CORRECT" || goldenSaving} className="rounded-lg border border-[#343D4C] px-3 py-2 text-xs font-medium text-[#F5F6F8] disabled:cursor-not-allowed disabled:opacity-35 cursor-pointer">{goldenSaving ? "Creating…" : "Create Golden Draft"}</button>
                )}
              </div>
              {reviewVerdict === "CORRECT" && !detail.review && <p className="mt-2 text-[10px] text-[#697386]">Save the review first, then create the Golden Draft.</p>}
            </section>

            <details className="rounded-xl border border-[#242A35] bg-[#10141B] p-4">
              <summary className="flex cursor-pointer list-none items-center gap-2 text-xs font-semibold text-[#B5BBC5]"><Route className="h-4 w-4" /> Chi tiết kỹ thuật nâng cao</summary>
              <div className="mb-3 mt-4 text-[11px] text-[#697386]">Dành cho quản trị viên kỹ thuật khi cần điều tra một lượt xử lý.</div>
              <div className="space-y-2">
                {detail.spans.map((span, index) => (
                  <div key={span.id} className="flex items-center gap-3 rounded-lg border border-[#242A35] bg-[#141820] px-3 py-2.5">
                    <div className="flex h-6 w-6 items-center justify-center rounded-full bg-[#191E28] border border-[#242A35] font-mono text-[10px] text-[#DCE6F2]">{index + 1}</div>
                    <div className="min-w-0 flex-1"><div className="text-xs font-medium text-[#F5F6F8]">{span.spanType.replaceAll("_", " ")}</div><div className="text-[10px] text-[#697386]">{span.providerUsed || "deterministic"}{span.modelUsed ? ` · ${span.modelUsed}` : ""}</div></div>
                    <span className="font-mono text-[10px] text-[#8B93A1]">{span.latencyMs} ms</span>
                  </div>
                ))}
              </div>

              <section className="mt-5 rounded-xl border border-[#242A35] bg-[#141820] p-4">
              <div className="flex items-center justify-between gap-3">
                <div><h3 className="text-sm font-semibold text-[#F5F6F8]">Reconstructed context</h3><p className="mt-1 text-xs text-[#8B93A1]">Rebuild the exact prompt inputs from saved component versions.</p></div>
                <button onClick={() => void reconstruct()} disabled={contextLoading} className="shrink-0 rounded-lg bg-[#DCE6F2] px-3 py-2 text-xs font-semibold text-[#0B0D12] disabled:opacity-50">
                  {contextLoading ? "Rebuilding…" : "Reconstruct"}
                </button>
              </div>
              {context && (
                <div className="mt-4 space-y-3 border-t border-[#242A35] pt-4">
                  <div className="flex items-center gap-2"><span className={`rounded-md border px-2 py-1 text-[10px] font-semibold ${context.hashMatches ? statusStyle("DONE") : statusStyle("FAILED")}`}>{context.status}</span><span className="text-xs text-[#8B93A1]">Hash {context.hashMatches ? "matches" : "does not match"}</span></div>
                  <div className="text-xs text-[#B5BBC5]">Resolved sources: {context.resolvedChunkIds.length} · Missing: {context.missingChunkIds.length}</div>
                  {context.warnings.map((warning) => <div key={warning} className="rounded-lg border border-amber-500/20 bg-amber-500/5 p-2.5 text-xs text-amber-200">{warning}</div>)}
                  {context.prompt && <pre className="max-h-80 overflow-auto whitespace-pre-wrap rounded-lg bg-[#090B0F] p-3 text-[11px] leading-5 text-[#B5BBC5]">{context.prompt}</pre>}
                </div>
              )}
              </section>
            </details>
          </div>
        )}
      </div>
    </Drawer>
  );
}

export function QualityView({ workspaceId }: { workspaceId?: string | null }) {
  const [overview, setOverview] = useState<QualityOverview | null>(null);
  const [responses, setResponses] = useState<QualityResponseItem[]>([]);
  const [cursor, setCursor] = useState<string | null>(null);
  const [hasMore, setHasMore] = useState(false);
  const [loading, setLoading] = useState(true);
  const [selectedTraceId, setSelectedTraceId] = useState<string | null>(null);
  const [status, setStatus] = useState("");
  const [conversationId, setConversationId] = useState("");
  const [deploymentMode, setDeploymentMode] = useState<"" | "SHADOW" | "LIVE">("");

  const load = useCallback(async (append = false) => {
    if (!workspaceId) return;
    setLoading(true);
    try {
      const [summary, page] = await Promise.all([
        append && overview ? Promise.resolve(overview) : finAiQualityService.overview(7),
        finAiQualityService.responses({ limit: 20, cursor: append ? cursor : null, status: status || undefined, conversationId: conversationId.trim() || undefined, deploymentMode: deploymentMode || undefined }),
      ]);
      setOverview(summary);
      setResponses((current) => append ? [...current, ...page.items] : page.items);
      setCursor(page.nextCursor ?? null);
      setHasMore(page.hasMore);
    } catch { toast.error("Could not load AI quality data."); }
    finally { setLoading(false); }
  }, [workspaceId, overview, cursor, status, conversationId, deploymentMode]);

  useEffect(() => {
    if (!workspaceId) return;
    const controller = new AbortController();
    Promise.all([
      finAiQualityService.overview(7, controller.signal),
      finAiQualityService.responses({ limit: 20, signal: controller.signal }),
    ]).then(([summary, page]) => {
      setOverview(summary);
      setResponses(page.items);
      setCursor(page.nextCursor ?? null);
      setHasMore(page.hasMore);
    }).catch(() => {
      if (!controller.signal.aborted) toast.error("Could not load AI quality data.");
    }).finally(() => {
      if (!controller.signal.aborted) setLoading(false);
    });
    return () => controller.abort();
  }, [workspaceId]);

  const metrics = useMemo(() => [
    { label: "Grounded responses", value: `${overview?.groundedRate.value ?? 0}%`, detail: `${overview?.groundedRate.numerator ?? 0} of ${overview?.groundedRate.denominator ?? 0} turns`, icon: ShieldCheck },
    { label: "Human handoff rate", value: `${overview?.handoffRate.value ?? 0}%`, detail: `${overview?.handoffRate.numerator ?? 0} routed to people`, icon: Route },
    { label: "Clarification rate", value: `${overview?.clarificationRate.value ?? 0}%`, detail: `${overview?.clarificationRate.numerator ?? 0} asked for more context`, icon: CircleHelp },
    { label: "Flagged reviews", value: `${overview?.flaggedReviews ?? 0}`, detail: "Incorrect or awaiting follow-up", icon: AlertTriangle },
  ], [overview]);

  return (
    <div className="mx-auto max-w-7xl space-y-6 p-6 text-[#B5BBC5] sm:p-8">
      <div className="flex flex-col justify-between gap-4 border-b border-[#242A35] pb-5 sm:flex-row sm:items-end">
        <div><div className="text-[10px] font-semibold uppercase tracking-[0.18em] text-[#DCE6F2]">Runtime observability</div><h1 className="mt-1.5 text-2xl font-semibold tracking-tight text-[#F5F6F8]">Quality & Health</h1><p className="mt-1.5 text-sm text-[#8B93A1]">Investigate real AI turns in Shadow and Live without exposing customer PII.</p></div>
        <a href="/dashboard/reports" className="inline-flex h-9 items-center gap-2 rounded-lg border border-[#242A35] bg-[#141820] px-3.5 text-xs font-medium text-[#F5F6F8] hover:bg-[#191E28]">Long-term reports <ArrowRight className="h-3.5 w-3.5" /></a>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">{metrics.map((metric) => <MetricCard key={metric.label} {...metric} />)}</div>

      <section className="overflow-hidden rounded-xl border border-[#242A35] bg-[#141820]">
        <div className="flex flex-col gap-3 border-b border-[#242A35] p-4 lg:flex-row lg:items-center lg:justify-between">
          <div><h2 className="text-sm font-semibold text-[#F5F6F8]">Recent AI responses</h2><p className="mt-1 text-xs text-[#8B93A1]">{overview?.totalTurns ?? 0} runtime turns in the last 7 days</p></div>
          <div className="flex flex-wrap gap-2">
            <input value={conversationId} onChange={(event) => setConversationId(event.target.value)} placeholder="Conversation ID" className="h-9 min-w-56 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-white outline-none hover:border-[#343D4C] focus:border-[#DCE6F2] focus-visible:ring-1 focus-visible:ring-[#DCE6F2]" />
            <select value={status} onChange={(event) => setStatus(event.target.value)} className="h-9 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-white outline-none"><option value="">All outcomes</option><option value="DONE">Answered</option><option value="HANDOFF_PENDING">Handoff</option><option value="AWAITING_INFO">Clarification</option><option value="FAILED">Failed</option></select>
            <select value={deploymentMode} onChange={(event) => setDeploymentMode(event.target.value as "" | "SHADOW" | "LIVE")} className="h-9 rounded-lg border border-[#242A35] bg-[#0B0D12] px-3 text-xs text-white outline-none"><option value="">Mọi môi trường</option><option value="SHADOW">Chạy thử (Shadow)</option><option value="LIVE">Đang phục vụ khách</option></select>
            <button onClick={() => { setCursor(null); void load(false); }} className="inline-flex h-9 items-center gap-2 rounded-lg bg-[#DCE6F2] px-3 text-xs font-semibold text-[#0B0D12]"><FileSearch className="h-3.5 w-3.5" /> Apply</button>
          </div>
        </div>

        <div className="divide-y divide-[#242A35]">
          {!loading && responses.length === 0 && <div className="p-12 text-center"><CheckCircle2 className="mx-auto h-6 w-6 text-[#697386]" /><p className="mt-3 text-sm text-[#8B93A1]">No runtime traces match these filters.</p></div>}
          {responses.map((item) => (
            <button key={item.traceId} onClick={() => setSelectedTraceId(item.traceId)} className="grid w-full gap-3 p-4 text-left transition hover:bg-[#191E28] md:grid-cols-[minmax(0,1fr)_auto_auto_auto] md:items-center">
              <div className="min-w-0"><div className="truncate text-sm font-medium text-[#F5F6F8]">{item.queryPreview || "No question preview"}</div><div className="mt-1 flex flex-wrap gap-2 text-[10px] text-[#697386]"><span>{item.channelType.replaceAll("_", " ")}</span><span>·</span><span>{item.deploymentMode}</span><span>·</span><span>{formatTime(item.startedAt)}</span></div></div>
              <span className={`w-fit rounded-md border px-2 py-1 text-[10px] font-semibold ${statusStyle(item.status)}`}>{statusLabel(item.status)}</span>
              <span className="flex items-center gap-1 font-mono text-[10px] text-[#8B93A1]"><Clock3 className="h-3 w-3" /> {item.latencyMs} ms</span>
              <ChevronRight className="h-4 w-4 text-[#697386]" />
            </button>
          ))}
          {loading && <div className="flex items-center justify-center gap-2 p-8 text-xs text-[#8B93A1]"><RefreshCw className="h-4 w-4 animate-spin" /> Loading runtime traces…</div>}
        </div>
        {hasMore && !loading && <div className="border-t border-[#242A35] p-3 text-center"><button onClick={() => void load(true)} className="rounded-lg border border-[#343D4C] px-4 py-2 text-xs font-medium text-white hover:bg-[#191E28]">Load older responses</button></div>}
      </section>
      {selectedTraceId && (
        <TraceInspector key={selectedTraceId} traceId={selectedTraceId} onClose={() => setSelectedTraceId(null)} />
      )}
    </div>
  );
}
