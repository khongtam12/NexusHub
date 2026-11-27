"use client";

import { forwardRef, useMemo, useState } from "react";
import { Alert, Skeleton } from "antd";
import { Check, ChevronDown, ChevronRight, Copy, Eye, EyeOff, ShieldAlert, X } from "lucide-react";
import {
  formatDuration,
  formatTimeOnly,
  redactPiiInJson,
  SPAN_TYPE_LABELS,
  type TraceSpanItem,
} from "../ai-ops-utils";

interface TraceSpansPanelProps {
  selectedTraceId: string;
  spans: TraceSpanItem[];
  loading: boolean;
  error: string | null;
  isSuperAdmin: boolean;
  showDebugPayload: boolean;
  copiedKey: string | null;
  onCopy: (e: React.MouseEvent, key: string, value: string, label: string) => void;
  onToggleDebugPayload: () => void;
  onClose: () => void;
}

export const TraceSpansPanel = forwardRef<HTMLElement, TraceSpansPanelProps>(
  function TraceSpansPanel(
    {
      selectedTraceId,
      spans,
      loading,
      error,
      isSuperAdmin,
      showDebugPayload,
      copiedKey,
      onCopy,
      onToggleDebugPayload,
      onClose,
    },
    ref,
  ) {
    const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});

    const summary = useMemo(() => {
      if (!spans.length) return null;
      const totalLatency = spans.reduce((acc, s) => acc + (s.latency_ms ?? 0), 0);
      const totalInputTokens = spans.reduce((acc, s) => acc + (s.input_tokens ?? 0), 0);
      const totalOutputTokens = spans.reduce((acc, s) => acc + (s.output_tokens ?? 0), 0);
      return { totalLatency, totalInputTokens, totalOutputTokens };
    }, [spans]);

    const toggleExpand = (id: string) => {
      if (!showDebugPayload) return;
      setExpandedIds((prev) => ({ ...prev, [id]: !prev[id] }));
    };

    return (
      <section
        ref={ref}
        className="scroll-mt-6 overflow-hidden rounded-xl border border-white/[0.12] bg-[#111318]"
      >
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[0.06] px-5 py-3.5">
          <div className="flex flex-wrap items-center gap-2.5">
            <h2 className="text-sm font-semibold text-[#F5F6F8]">Chi tiết chuỗi bước xử lý</h2>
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
                {spans.length} bước · {formatDuration(summary.totalLatency)} ·{" "}
                {summary.totalInputTokens.toLocaleString("vi-VN")} /{" "}
                {summary.totalOutputTokens.toLocaleString("vi-VN")} tokens
              </span>
            )}
          </div>

          <div className="flex items-center gap-2">
            {isSuperAdmin && spans.length > 0 && (
              <button
                type="button"
                disabled={loading}
                onClick={onToggleDebugPayload}
                className={`inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1.5 text-xs font-medium transition disabled:opacity-50 ${
                  showDebugPayload
                    ? "border-amber-500/35 bg-amber-500/10 text-amber-200"
                    : "border-white/[0.1] bg-transparent text-[#9BA3B2] hover:bg-white/[0.05] hover:text-[#D1D7E0]"
                }`}
              >
                {showDebugPayload ? (
                  <>
                    <EyeOff className="h-3.5 w-3.5" />
                    Ẩn payload gỡ lỗi
                  </>
                ) : (
                  <>
                    <Eye className="h-3.5 w-3.5" />
                    Hiện payload gỡ lỗi
                  </>
                )}
              </button>
            )}

            <button
              type="button"
              onClick={onClose}
              className="rounded-lg p-1 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
              title="Đóng chi tiết trace"
            >
              <X className="h-4 w-4" />
            </button>
          </div>
        </div>

        {/* Body */}
        <div className="flex flex-col gap-3 p-5">
          {showDebugPayload && (
            <div className="flex items-center gap-2 rounded-lg border border-amber-500/25 bg-amber-500/[0.06] px-3.5 py-2 text-xs text-amber-200">
              <ShieldAlert className="h-4 w-4 shrink-0" />
              <span>
                Chế độ gỡ lỗi đang bật (email và số điện thoại được tự động che). Bấm vào từng bước
                để mở xem chi tiết đầu vào / đầu ra.
              </span>
            </div>
          )}

          {loading ? (
            <Skeleton active paragraph={{ rows: 4 }} />
          ) : error ? (
            <Alert type="warning" showIcon title={error} />
          ) : (
            <div className="flex flex-col gap-2">
              {/* Column header row */}
              <div className="hidden items-center justify-between gap-3 px-4 py-1 text-[11px] font-medium uppercase tracking-wider text-[#6B7280] sm:flex">
                <span>Bước xử lý &amp; Mô hình</span>
                <div className="flex shrink-0 items-center gap-4">
                  <span className="w-[128px] text-right">Độ trễ</span>
                  <span className="w-28 text-right">Token (Vào / Ra)</span>
                  <span className="w-20 text-right">Thời điểm</span>
                </div>
              </div>

              {spans.map((span, index) => {
                const isExpanded = showDebugPayload && Boolean(expandedIds[span.id]);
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
                    <button
                      type="button"
                      onClick={() => toggleExpand(span.id)}
                      disabled={!showDebugPayload}
                      className={`flex w-full flex-wrap items-center justify-between gap-3 px-4 py-3 text-left transition ${
                        showDebugPayload
                          ? "cursor-pointer hover:bg-white/[0.03]"
                          : "cursor-default"
                      }`}
                    >
                      {/* Left: Step number + Vietnamese label + raw code */}
                      <div className="flex min-w-0 items-center gap-2.5">
                        {showDebugPayload ? (
                          isExpanded ? (
                            <ChevronDown className="h-3.5 w-3.5 shrink-0 text-[#9BA3B2]" />
                          ) : (
                            <ChevronRight className="h-3.5 w-3.5 shrink-0 text-[#6B7280]" />
                          )
                        ) : null}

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
                    </button>

                    {/* Expanded JSON Payload */}
                    {isExpanded && (
                      <div className="grid grid-cols-1 gap-3 border-t border-white/[0.06] bg-[#0B0D12] p-4 lg:grid-cols-2">
                        <div className="min-w-0">
                          <div className="mb-1.5 flex items-center justify-between">
                            <span className="text-[11px] font-semibold uppercase tracking-wider text-[#9BA3B2]">
                              Đầu vào (Input)
                            </span>
                            <button
                              type="button"
                              onClick={(e) =>
                                onCopy(
                                  e,
                                  `in-${span.id}`,
                                  redactPiiInJson(span.input_summary),
                                  "JSON đầu vào",
                                )
                              }
                              className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
                            >
                              {copiedKey === `in-${span.id}` ? (
                                <Check className="h-3 w-3 text-emerald-400" />
                              ) : (
                                <Copy className="h-3 w-3" />
                              )}
                              Sao chép
                            </button>
                          </div>
                          <pre className="max-h-60 overflow-auto rounded-lg border border-white/[0.06] bg-[#111318] p-3 font-mono text-[11px] leading-relaxed text-sky-300">
                            {redactPiiInJson(span.input_summary)}
                          </pre>
                        </div>

                        <div className="min-w-0">
                          <div className="mb-1.5 flex items-center justify-between">
                            <span className="text-[11px] font-semibold uppercase tracking-wider text-[#9BA3B2]">
                              Đầu ra (Output)
                            </span>
                            <button
                              type="button"
                              onClick={(e) =>
                                onCopy(
                                  e,
                                  `out-${span.id}`,
                                  redactPiiInJson(span.output_summary),
                                  "JSON đầu ra",
                                )
                              }
                              className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
                            >
                              {copiedKey === `out-${span.id}` ? (
                                <Check className="h-3 w-3 text-emerald-400" />
                              ) : (
                                <Copy className="h-3 w-3" />
                              )}
                              Sao chép
                            </button>
                          </div>
                          <pre className="max-h-60 overflow-auto rounded-lg border border-white/[0.06] bg-[#111318] p-3 font-mono text-[11px] leading-relaxed text-emerald-300">
                            {redactPiiInJson(span.output_summary)}
                          </pre>
                        </div>
                      </div>
                    )}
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
