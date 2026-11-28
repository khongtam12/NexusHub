"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Drawer } from "antd";
import {
  AlertTriangle,
  ArrowRight,
  BookOpen,
  CheckCircle2,
  ChevronRight,
  CircleHelp,
  Clock3,
  RefreshCw,
  Route,
  Search,
  XCircle,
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

function formatResponseTime(latencyMs: number) {
  if (latencyMs < 1000) return `${latencyMs} ms`;
  const seconds = latencyMs / 1000;
  if (seconds < 60) return `${seconds.toFixed(1)}s`;
  const mins = Math.floor(seconds / 60);
  const rem = Math.round(seconds % 60);
  return rem > 0 ? `${mins}m ${rem}s` : `${mins}m`;
}

function formatChannelName(channelType: string) {
  switch (channelType) {
    case "WEB_WIDGET":
      return "Web chat";
    case "FB_MESSENGER":
      return "Messenger";
    case "TELEGRAM":
      return "Telegram";
    case "ZALO_BOT":
      return "Zalo Bot";
    case "EMAIL":
      return "Email";
    default:
      return channelType.replaceAll("_", " ");
  }
}

function formatModeLabel(mode: string) {
  if (mode === "LIVE") return "Live";
  if (mode === "SHADOW") return "Internal preview";
  return mode;
}

function statusStyle(status: string) {
  if (status === "DONE") return "border-emerald-500/20 bg-emerald-500/10 text-emerald-300";
  if (status === "HANDOFF_PENDING" || status === "AWAITING_INFO") {
    return "border-amber-500/20 bg-amber-500/10 text-amber-200";
  }
  if (status === "FAILED") return "border-rose-500/20 bg-rose-500/10 text-rose-300";
  return "border-white/[0.08] bg-[#161922] text-[#9BA3B2]";
}

function statusLabel(status: string) {
  const labels: Record<string, string> = {
    DONE: "Answered",
    HANDOFF_PENDING: "Handed off",
    AWAITING_INFO: "Clarified",
    FAILED: "Needs attention",
    PROCESSING: "In progress",
    CANCELLED: "Stopped",
  };
  return labels[status] ?? status.replaceAll("_", " ");
}

function MetricCard({
  label,
  value,
  detail,
  icon: Icon,
}: {
  label: string;
  value: string;
  detail: string;
  icon: typeof BookOpen;
}) {
  return (
    <div className="rounded-xl border border-white/[0.07] bg-[#12151C] p-5">
      <div className="flex items-center justify-between">
        <span className="text-xs text-[#8B93A1]">{label}</span>
        <Icon className="h-4 w-4 text-[#8B93A1]" />
      </div>
      <div className="mt-3 text-2xl font-semibold tracking-tight text-[#F5F6F8] tabular-nums">{value}</div>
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
    finAiQualityService
      .detail(traceId, controller.signal)
      .then((value) => {
        setDetail(value);
        setReviewVerdict(value.review?.verdict ?? null);
        setReviewNote(value.review?.note ?? "");
      })
      .catch(() => {
        if (!controller.signal.aborted) {
          toast.error("Could not load details for this reply.");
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
    try {
      setContext(await finAiQualityService.reconstruct(traceId));
    } catch {
      toast.error("Technical context is unavailable for this reply.");
    } finally {
      setContextLoading(false);
    }
  };

  const saveReview = async () => {
    if (!reviewVerdict) return;
    setReviewSaving(true);
    try {
      const review = await finAiQualityService.review(traceId, reviewVerdict, reviewNote);
      setDetail((current) => (current ? { ...current, review } : current));
      toast.success("Reply feedback saved.");
    } catch {
      toast.error("Could not save feedback right now.");
    } finally {
      setReviewSaving(false);
    }
  };

  const createGolden = async () => {
    setGoldenSaving(true);
    try {
      const golden = await finAiQualityService.createGoldenDraft(traceId);
      setDetail((current) =>
        current?.review
          ? {
              ...current,
              review: { ...current.review, goldenCaseId: golden.id },
            }
          : current,
      );
      toast.success("Saved as a sample question in Test Replies.");
    } catch {
      toast.error("Mark this reply as helpful before saving it as a sample test.");
    } finally {
      setGoldenSaving(false);
    }
  };

  return (
    <Drawer
      open
      onClose={onClose}
      width={620}
      title={null}
      styles={{ body: { padding: 0, background: "#0B0D12" }, header: { display: "none" } }}
    >
      <div className="min-h-full font-sans text-[#B5BBC5]">
        <header className="sticky top-0 z-10 flex items-start justify-between border-b border-white/[0.07] bg-[#0B0D12]/95 p-5 backdrop-blur">
          <div>
            <div className="text-xs text-[#8B93A1]">Insights</div>
            <h2 className="mt-1 text-lg font-medium text-[#F5F6F8]">Reply details</h2>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg border border-white/[0.08] p-2 text-[#8B93A1] hover:bg-[#191E28] hover:text-[#F5F6F8] cursor-pointer"
            aria-label="Close details"
          >
            <XCircle className="h-4 w-4" />
          </button>
        </header>

        {loading || !detail ? (
          <div className="flex h-64 items-center justify-center gap-2 text-sm text-[#8B93A1]">
            <RefreshCw className="h-4 w-4 animate-spin" /> Loading reply details…
          </div>
        ) : (
          <div className="space-y-5 p-5">
            <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-4">
              <div className="flex flex-wrap items-center gap-2">
                <span className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${statusStyle(detail.status)}`}>
                  {statusLabel(detail.status)}
                </span>
                <span className="rounded-full border border-white/[0.08] bg-[#161922] px-2.5 py-0.5 text-[11px] text-[#9BA3B2]">
                  {formatModeLabel(detail.deploymentMode)}
                </span>
                <span className="text-[11px] text-[#8B93A1]">{formatTime(detail.startedAt)}</span>
              </div>
              <p className="mt-4 text-sm leading-6 text-[#F5F6F8]">{detail.queryPreview}</p>
              <div className="mt-4 grid grid-cols-3 gap-2 text-center">
                <div className="rounded-lg border border-white/[0.06] bg-[#161922]/70 p-2.5">
                  <div className="text-sm font-medium text-[#F5F6F8] tabular-nums">
                    {formatResponseTime(detail.latencyMs)}
                  </div>
                  <div className="mt-0.5 text-[11px] text-[#8B93A1]">Response time</div>
                </div>
                <div className="rounded-lg border border-white/[0.06] bg-[#161922]/70 p-2.5">
                  <div className="text-sm font-medium text-[#F5F6F8] tabular-nums">{detail.citationCount}</div>
                  <div className="mt-0.5 text-[11px] text-[#8B93A1]">Sources cited</div>
                </div>
                <div className="rounded-lg border border-white/[0.06] bg-[#161922]/70 p-2.5">
                  <div className="text-sm font-medium text-[#F5F6F8]">{detail.grounded ? "Yes" : "No"}</div>
                  <div className="mt-0.5 text-[11px] text-[#8B93A1]">Used help content</div>
                </div>
              </div>
            </section>

            <section className="rounded-xl border border-white/[0.07] bg-[#12151C] p-4">
              <div className="flex items-start justify-between gap-3">
                <div>
                  <h3 className="text-sm font-medium text-[#F5F6F8]">Team review</h3>
                  <p className="mt-1 text-xs leading-5 text-[#8B93A1]">
                    Rate whether Fin handled this conversation well or needs help-content updates.
                  </p>
                </div>
                {detail.review && (
                  <span className="text-[11px] text-[#8B93A1]">Reviewed {formatTime(detail.review.reviewedAt)}</span>
                )}
              </div>
              <div className="mt-4 grid grid-cols-3 gap-2">
                {([
                  ["CORRECT", "Helpful", CheckCircle2],
                  ["INCORRECT", "Needs fix", XCircle],
                  ["NEEDS_REVIEW", "Follow up", CircleHelp],
                ] as const).map(([value, label, Icon]) => (
                  <button
                    key={value}
                    type="button"
                    onClick={() => setReviewVerdict(value)}
                    className={`flex min-h-16 flex-col items-center justify-center gap-1 rounded-lg border text-xs font-medium transition cursor-pointer ${
                      reviewVerdict === value
                        ? "border-white/[0.22] bg-[#191E28] text-white"
                        : "border-white/[0.07] bg-[#0B0D12] text-[#8B93A1] hover:border-white/[0.14] hover:text-[#F5F6F8]"
                    }`}
                  >
                    <Icon className="h-4 w-4" />
                    {label}
                  </button>
                ))}
              </div>
              <textarea
                value={reviewNote}
                onChange={(event) => setReviewNote(event.target.value)}
                maxLength={1000}
                rows={3}
                placeholder="Add a short note or explain what Fin should answer differently…"
                className="mt-3 w-full resize-none rounded-lg border border-white/[0.08] bg-[#0B0D12] p-3 text-xs leading-5 text-white outline-none hover:border-white/[0.16] focus:border-[#DCE6F2]"
              />
              <div className="mt-3 flex flex-wrap items-center justify-between gap-2">
                <button
                  type="button"
                  onClick={() => void saveReview()}
                  disabled={!reviewVerdict || reviewSaving}
                  className="rounded-lg bg-[#F5F6F8] px-3.5 py-2 text-xs font-medium text-[#0B0D12] hover:bg-white disabled:opacity-40 cursor-pointer"
                >
                  {reviewSaving ? "Saving…" : "Save feedback"}
                </button>
                {detail.review?.goldenCaseId ? (
                  <span className="text-xs text-emerald-300">Saved to Test Replies</span>
                ) : (
                  <button
                    type="button"
                    onClick={() => void createGolden()}
                    disabled={detail.review?.verdict !== "CORRECT" || goldenSaving}
                    className="rounded-lg border border-white/[0.1] px-3 py-2 text-xs font-medium text-[#F5F6F8] hover:bg-[#191E28] disabled:cursor-not-allowed disabled:opacity-35 cursor-pointer"
                  >
                    {goldenSaving ? "Saving…" : "Save as sample test"}
                  </button>
                )}
              </div>
              {reviewVerdict === "CORRECT" && !detail.review && (
                <p className="mt-2 text-[11px] text-[#8B93A1]">Save your feedback first to keep it as a sample test.</p>
              )}
            </section>

            <details className="rounded-xl border border-white/[0.07] bg-[#12151C] p-4">
              <summary className="flex cursor-pointer list-none items-center gap-2 text-xs font-medium text-[#9BA3B2] hover:text-[#F5F6F8]">
                <Route className="h-4 w-4" /> Technical details
              </summary>
              <div className="mt-3 text-[11px] text-[#8B93A1]">
                Reference ID: <span className="select-all text-[#D1D7E0]">{traceId}</span>
              </div>
              <div className="mt-3 space-y-2">
                {detail.spans.map((span, index) => (
                  <div
                    key={span.id}
                    className="flex items-center gap-3 rounded-lg border border-white/[0.06] bg-[#161922] px-3 py-2.5"
                  >
                    <div className="flex h-6 w-6 items-center justify-center rounded-full border border-white/[0.08] bg-[#12151C] text-[10px] text-[#D1D7E0]">
                      {index + 1}
                    </div>
                    <div className="min-w-0 flex-1">
                      <div className="text-xs font-medium text-[#F5F6F8]">{span.spanType.replaceAll("_", " ")}</div>
                      <div className="text-[11px] text-[#8B93A1]">
                        {span.providerUsed || "rule-based"}
                        {span.modelUsed ? ` · ${span.modelUsed}` : ""}
                      </div>
                    </div>
                    <span className="text-[11px] text-[#8B93A1] tabular-nums">{formatResponseTime(span.latencyMs)}</span>
                  </div>
                ))}
              </div>

              <section className="mt-5 rounded-xl border border-white/[0.06] bg-[#161922]/60 p-4">
                <div className="flex items-center justify-between gap-3">
                  <div>
                    <h3 className="text-xs sm:text-sm font-medium text-[#F5F6F8]">Reconstructed context</h3>
                    <p className="mt-1 text-xs text-[#8B93A1]">
                      Inspect the saved sources and instructions used for this reply.
                    </p>
                  </div>
                  <button
                    type="button"
                    onClick={() => void reconstruct()}
                    disabled={contextLoading}
                    className="shrink-0 rounded-lg border border-white/[0.1] bg-[#12151C] px-3 py-2 text-xs font-medium text-[#F5F6F8] hover:bg-[#191E28] disabled:opacity-50 cursor-pointer"
                  >
                    {contextLoading ? "Loading…" : "Inspect context"}
                  </button>
                </div>
                {context && (
                  <div className="mt-4 space-y-3 border-t border-white/[0.06] pt-4">
                    <div className="flex items-center gap-2">
                      <span
                        className={`rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${
                          context.hashMatches ? statusStyle("DONE") : statusStyle("FAILED")
                        }`}
                      >
                        {context.status}
                      </span>
                      <span className="text-xs text-[#8B93A1]">
                        Hash {context.hashMatches ? "matches" : "does not match"}
                      </span>
                    </div>
                    <div className="text-xs text-[#B5BBC5]">
                      Resolved sources: {context.resolvedChunkIds.length} · Missing: {context.missingChunkIds.length}
                    </div>
                    {context.warnings.map((warning) => (
                      <div
                        key={warning}
                        className="rounded-lg border border-amber-500/20 bg-amber-500/[0.06] p-2.5 text-xs text-amber-200"
                      >
                        {warning}
                      </div>
                    ))}
                    {context.prompt && (
                      <pre className="max-h-80 overflow-auto whitespace-pre-wrap rounded-lg bg-[#090B0F] p-3 text-[11px] leading-5 text-[#B5BBC5]">
                        {context.prompt}
                      </pre>
                    )}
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

  const load = useCallback(
    async (append = false) => {
      if (!workspaceId) return;
      setLoading(true);
      try {
        const [summary, page] = await Promise.all([
          append && overview ? Promise.resolve(overview) : finAiQualityService.overview(7),
          finAiQualityService.responses({
            limit: 20,
            cursor: append ? cursor : null,
            status: status || undefined,
            conversationId: conversationId.trim() || undefined,
            deploymentMode: deploymentMode || undefined,
          }),
        ]);
        setOverview(summary);
        setResponses((current) => (append ? [...current, ...page.items] : page.items));
        setCursor(page.nextCursor ?? null);
        setHasMore(page.hasMore);
      } catch {
        toast.error("Could not load reply quality data.");
      } finally {
        setLoading(false);
      }
    },
    [workspaceId, overview, cursor, status, conversationId, deploymentMode],
  );

  useEffect(() => {
    if (!workspaceId) return;
    const controller = new AbortController();
    Promise.all([
      finAiQualityService.overview(7, controller.signal),
      finAiQualityService.responses({ limit: 20, signal: controller.signal }),
    ])
      .then(([summary, page]) => {
        setOverview(summary);
        setResponses(page.items);
        setCursor(page.nextCursor ?? null);
        setHasMore(page.hasMore);
      })
      .catch(() => {
        if (!controller.signal.aborted) toast.error("Could not load reply quality data.");
      })
      .finally(() => {
        if (!controller.signal.aborted) setLoading(false);
      });
    return () => controller.abort();
  }, [workspaceId]);

  const metrics = useMemo(
    () => [
      {
        label: "Answers from help content",
        value: `${overview?.groundedRate.value ?? 0}%`,
        detail: `${overview?.groundedRate.numerator ?? 0} of ${overview?.groundedRate.denominator ?? 0} replies`,
        icon: BookOpen,
      },
      {
        label: "Handed off to team",
        value: `${overview?.handoffRate.value ?? 0}%`,
        detail: `${overview?.handoffRate.numerator ?? 0} sent to teammates`,
        icon: Route,
      },
      {
        label: "Asked follow-up questions",
        value: `${overview?.clarificationRate.value ?? 0}%`,
        detail: `${overview?.clarificationRate.numerator ?? 0} asked to clarify`,
        icon: CircleHelp,
      },
      {
        label: "Flagged for review",
        value: `${overview?.flaggedReviews ?? 0}`,
        detail: "Needs correction or follow-up",
        icon: AlertTriangle,
      },
    ],
    [overview],
  );

  return (
    <div className="mx-auto max-w-7xl space-y-6 p-6 font-sans text-[#B5BBC5] sm:p-8">
      <div className="flex flex-col justify-between gap-4 border-b border-white/[0.07] pb-6 sm:flex-row sm:items-end">
        <div>
          <div className="text-xs text-[#8B93A1]">Insights</div>
          <h1 className="mt-1 text-xl font-semibold tracking-tight text-[#F5F6F8] sm:text-2xl">
            Reply quality
          </h1>
          <p className="mt-1.5 text-xs sm:text-sm text-[#8B93A1]">
            Review how Fin answered recent customer questions and leave feedback for your team.
          </p>
        </div>
        <a
          href="/dashboard/reports"
          className="inline-flex h-9 shrink-0 items-center gap-2 rounded-lg border border-white/[0.08] bg-[#12151C] px-3.5 text-xs font-medium text-[#D1D7E0] transition-colors hover:bg-[#191E28] hover:text-[#F5F6F8]"
        >
          Full reports <ArrowRight className="h-3.5 w-3.5" />
        </a>
      </div>

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {metrics.map((metric) => (
          <MetricCard key={metric.label} {...metric} />
        ))}
      </div>

      <section className="overflow-hidden rounded-xl border border-white/[0.07] bg-[#12151C]">
        <div className="flex flex-col gap-3 border-b border-white/[0.06] p-4 sm:px-5 lg:flex-row lg:items-center lg:justify-between">
          <div>
            <h2 className="text-sm font-medium text-[#F5F6F8]">Recent Fin replies</h2>
            <p className="mt-1 text-xs text-[#8B93A1]">
              {overview?.totalTurns ?? 0} customer {(overview?.totalTurns ?? 0) === 1 ? "reply" : "replies"} in the last 7 days
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <input
              value={conversationId}
              onChange={(event) => setConversationId(event.target.value)}
              placeholder="Conversation ID..."
              className="h-9 min-w-52 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs text-white outline-none placeholder:text-[#687181] hover:border-white/[0.16] focus:border-[#DCE6F2]"
            />
            <select
              value={status}
              onChange={(event) => setStatus(event.target.value)}
              aria-label="Filter by outcome"
              className="h-9 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs text-white outline-none cursor-pointer"
            >
              <option value="">All statuses</option>
              <option value="DONE">Answered</option>
              <option value="HANDOFF_PENDING">Handed off</option>
              <option value="AWAITING_INFO">Clarified</option>
              <option value="FAILED">Needs attention</option>
            </select>
            <select
              value={deploymentMode}
              onChange={(event) => setDeploymentMode(event.target.value as "" | "SHADOW" | "LIVE")}
              aria-label="Filter by mode"
              className="h-9 rounded-lg border border-white/[0.08] bg-[#0B0D12] px-3 text-xs text-white outline-none cursor-pointer"
            >
              <option value="">All modes</option>
              <option value="LIVE">Live for customers</option>
              <option value="SHADOW">Internal preview</option>
            </select>
            <button
              type="button"
              onClick={() => {
                setCursor(null);
                void load(false);
              }}
              className="inline-flex h-9 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 text-xs font-medium text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
            >
              <Search className="h-3.5 w-3.5" /> Filter
            </button>
          </div>
        </div>

        <div className="divide-y divide-white/[0.06]">
          {!loading && responses.length === 0 && (
            <div className="p-12 text-center">
              <CheckCircle2 className="mx-auto h-6 w-6 text-[#8B93A1]" />
              <p className="mt-3 text-sm text-[#8B93A1]">No customer replies match these filters.</p>
            </div>
          )}
          {responses.map((item) => (
            <button
              key={item.traceId}
              type="button"
              onClick={() => setSelectedTraceId(item.traceId)}
              className="grid w-full gap-3 px-4 py-3.5 sm:px-5 text-left transition-colors hover:bg-[#161922] md:grid-cols-[minmax(0,1fr)_auto_auto_auto] md:items-center cursor-pointer"
            >
              <div className="min-w-0">
                <div className="truncate text-sm font-medium text-[#F5F6F8]">
                  {item.queryPreview || "Customer conversation"}
                </div>
                <div className="mt-1 flex flex-wrap gap-2 text-xs text-[#8B93A1]">
                  <span>{formatChannelName(item.channelType)}</span>
                  <span>·</span>
                  <span>{formatModeLabel(item.deploymentMode)}</span>
                  <span>·</span>
                  <span>{formatTime(item.startedAt)}</span>
                </div>
              </div>
              <span className={`w-fit rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${statusStyle(item.status)}`}>
                {statusLabel(item.status)}
              </span>
              <span className="flex items-center gap-1 text-xs text-[#8B93A1] tabular-nums">
                <Clock3 className="h-3.5 w-3.5" /> {formatResponseTime(item.latencyMs)}
              </span>
              <ChevronRight className="h-4 w-4 text-[#697386]" />
            </button>
          ))}
          {loading && (
            <div className="flex items-center justify-center gap-2 p-8 text-xs text-[#8B93A1]">
              <RefreshCw className="h-4 w-4 animate-spin" /> Loading recent replies…
            </div>
          )}
        </div>

        {hasMore && !loading && (
          <div className="border-t border-white/[0.06] p-3.5 text-center">
            <button
              type="button"
              onClick={() => void load(true)}
              className="rounded-lg border border-white/[0.1] bg-[#161922] px-4 py-2 text-xs font-medium text-[#F5F6F8] hover:border-white/[0.18] hover:bg-[#191E28] cursor-pointer"
            >
              Load older replies
            </button>
          </div>
        )}
      </section>

      {selectedTraceId && (
        <TraceInspector key={selectedTraceId} traceId={selectedTraceId} onClose={() => setSelectedTraceId(null)} />
      )}
    </div>
  );
}
