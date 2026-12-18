"use client";

import { forwardRef, useMemo } from "react";
import { Alert, Skeleton } from "antd";
import { Check, Copy, X } from "lucide-react";
import {
  formatDuration,
  formatTimeOnly,
  SPAN_TYPE_LABELS,
  type TraceSpanItem,
} from "../ai-ops-utils";

interface TraceSpansPanelProps {
  selectedTraceId: string;
  spans: TraceSpanItem[];
  loading: boolean;
  error: string | null;
  copiedKey: string | null;
  onCopy: (e: React.MouseEvent, key: string, value: string, label: string) => void;
  onClose: () => void;
}

export const TraceSpansPanel = forwardRef<HTMLElement, TraceSpansPanelProps>(
  function TraceSpansPanel(
    {
      selectedTraceId,
      spans,
      loading,
      error,
      copiedKey,
      onCopy,
      onClose,
    },
    ref,
  ) {
    const summary = useMemo(() => {
      if (!spans.length) return null;
      const totalLatency = spans.reduce((acc, s) => acc + (s.latency_ms ?? 0), 0);
      const totalInputTokens = spans.reduce((acc, s) => acc + (s.input_tokens ?? 0), 0);
      const totalOutputTokens = spans.reduce((acc, s) => acc + (s.output_tokens ?? 0), 0);
      return { totalLatency, totalInputTokens, totalOutputTokens };
    }, [spans]);

    return (
      <section
        ref={ref}
        className="scroll-mt-6 overflow-hidden rounded-xl border border-white/[0.12] bg-[#111318]"
      >
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[0.06] px-5 py-3.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-sm font-semibold text-[#F5F6F8]">Processing step details</h2>
            {selectedTraceId && (
              <button
                type="button"
                onClick={(e) => onCopy(e, "trace-id", selectedTraceId, "Trace ID")}
                className="inline-flex items-center gap-1 rounded border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 font-mono text-xs text-[#9BA3B2] transition hover:text-[#F5F6F8]"
              >
                {selectedTraceId}
                {copiedKey === "trace-id" ? (
                  <Check className="h-3 w-3 text-emerald-400" />
                ) : (
                  <Copy className="h-3 w-3" />
                )}
              </button>
            )}
            {summary && (
              <span className="text-xs text-[#6B7280]">
                {spans.length} steps · {formatDuration(summary.totalLatency)} ·{" "}
                {summary.totalInputTokens.toLocaleString("vi-VN")} /{" "}
                {summary.totalOutputTokens.toLocaleString("vi-VN")} tokens
              </span>
            )}
          </div>

          <div className="flex items-center gap-2">
            <button
              type="button"
              onClick={onClose}
              className="rounded-lg p-1 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
              title="Close trace details"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex flex-col gap-3 p-5">
          {loading ? (
            <Skeleton active paragraph={{ rows: 4 }} />
          ) : error ? (
            <Alert type="warning" showIcon title={error} />
          ) : (
            <div className="flex flex-col gap-2">
              {/* Column header row */}
              <div className="hidden items-center justify-between gap-3 px-4 py-1 text-[11px] font-medium uppercase tracking-wider text-[#6B7280] sm:flex">
                <span>Step &amp; model</span>
                <div className="flex shrink-0 items-center gap-4">
                  <span className="w-[128px] text-right">Latency</span>
                  <span className="w-28 text-right">Tokens (In / Out)</span>
                  <span className="w-20 text-right">Time</span>
                </div>
              </div>

              {spans.map((span, index) => {
                const latencyMs = span.latency_ms ?? 0;
                const totalLatency = summary?.totalLatency ?? 0;
                const latencyPct =
                  totalLatency > 0 ? Math.max(2, Math.round((latencyMs / totalLatency) * 100)) : 0;
                const stepLabel = SPAN_TYPE_LABELS[span.span_type] ?? span.span_type;
                const hasTokens = span.input_tokens != null || span.output_tokens != null;

                return (
                  <div
                    key={span.id}
                    className="overflow-hidden rounded-lg border border-white/[0.07] bg-[#141720]"
                  >
                    <div className="flex w-full flex-wrap items-center justify-between gap-3 px-4 py-3 text-left">
                      {/* Left: Step number + label + raw code */}
                      <div className="flex min-w-0 items-center gap-2.5">
                        <span className="inline-flex h-5 w-5 shrink-0 items-center justify-center rounded bg-white/[0.06] font-mono text-[11px] text-[#9BA3B2]">
                          {String(index + 1).padStart(2, "0")}
                        </span>

                        <div className="flex flex-wrap items-center gap-2">
                          <span className="text-xs font-medium text-[#F5F6F8]">{stepLabel}</span>
                          <span className="rounded border border-white/[0.08] bg-white/[0.03] px-1.5 py-0.5 font-mono text-[10px] text-[#9BA3B2]">
                            {span.span_type}
                          </span>
                          {span.model_used && (
                            <span className="font-mono text-[11px] text-[#6B7280]">
                              {span.provider_used ? `${span.provider_used} / ` : ""}
                              {span.model_used}
                            </span>
                          )}
                          {span.error_code && (
                            <span className="rounded border border-rose-500/30 bg-rose-500/10 px-1.5 py-0.5 font-mono text-[10px] text-rose-300">
                              {span.error_code}
                            </span>
                          )}
                        </div>
                      </div>

                      {/* Right: Latency bar + Tokens + Time */}
                      <div className="flex shrink-0 flex-wrap items-center gap-4 text-xs tabular-nums">
                        <div className="flex w-[128px] items-center justify-end gap-2">
                          <div className="hidden h-1.5 w-16 overflow-hidden rounded-full bg-white/[0.06] sm:block">
                            <div
                              className={`h-full rounded-full ${
                                latencyPct >= 50 ? "bg-amber-400/80" : "bg-emerald-400/70"
                              }`}
                              style={{ width: `${latencyPct}%` }}
                            />
                          </div>
                          <span className="w-14 text-right font-medium text-[#D1D7E0]">
                            {formatDuration(span.latency_ms)}
                          </span>
                        </div>

                        <div className="w-28 text-right text-[#9BA3B2]">
                          {hasTokens
                            ? `${(span.input_tokens ?? 0).toLocaleString("vi-VN")} / ${(
                                span.output_tokens ?? 0
                              ).toLocaleString("vi-VN")}`
                            : "—"}
                        </div>

                        <div className="w-20 text-right text-[#6B7280]">
                          {formatTimeOnly(span.started_at)}
                        </div>
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </div>
      </section>
    );
  },
);
