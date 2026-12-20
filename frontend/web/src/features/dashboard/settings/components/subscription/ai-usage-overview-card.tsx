"use client";

import { useEffect, useState } from "react";
import { Activity, ArrowUpRight, Plus, RefreshCw } from "lucide-react";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { tenantAiUsageService, type AiUsageDay, type AiUsageSummary } from "@/services/tenant-ai-usage.service";
import {
  tenantAiTopupService,
  type AiCreditTopupConfig,
  type AiCreditTopupOrder,
} from "@/services/tenant-ai-topup.service";
import { BuyAiCreditsModal } from "./buy-ai-credits-modal";

const credits = new Intl.NumberFormat("en", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const intFmt = new Intl.NumberFormat("en");
const vndFmt = new Intl.NumberFormat("vi-VN", { style: "currency", currency: "VND", maximumFractionDigits: 0 });
const percentage = new Intl.NumberFormat("en", { style: "percent", maximumFractionDigits: 0 });
const periodDay = new Intl.DateTimeFormat("en", { month: "short", day: "numeric" });
const chartDay = new Intl.DateTimeFormat("en", { month: "short", day: "numeric", timeZone: "UTC" });
const updatedAt = new Intl.DateTimeFormat("en", { dateStyle: "medium", timeStyle: "short" });

const INELIGIBLE_LABELS: Record<string, string> = {
  SUBSCRIPTION_NOT_ACTIVE: "Active subscription required to buy add-on credits",
  BILLING_PERIOD_ENDING_SOON: "Current billing period ends within 15 minutes",
  BILLING_PERIOD_UNAVAILABLE: "Billing period unavailable",
  SUBSCRIPTION_NOT_FOUND: "Subscription required",
};

const ORDER_STATUS_META: Record<string, { label: string; className: string }> = {
  PAID: { label: "Paid", className: "bg-emerald-500/15 text-emerald-300" },
  PENDING: { label: "Pending", className: "bg-amber-500/15 text-amber-300" },
  EXPIRED: { label: "Expired", className: "bg-slate-700/80 text-slate-300" },
  CANCELED: { label: "Canceled", className: "bg-slate-700/80 text-slate-300" },
  MANUAL_REVIEW: { label: "Needs review", className: "bg-rose-500/15 text-rose-300" },
};

function parseUtcDate(value: string): Date {
  return /(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? new Date(value) : new Date(`${value}Z`);
}

function formatCredits(micro: number) {
  return credits.format(micro / 1_000_000);
}

export function AiUsageOverviewCard({
  tenantId,
  refreshKey,
  onCreditsPurchased,
  section = "all",
}: {
  tenantId: string;
  refreshKey: number;
  onCreditsPurchased?: () => void;
  section?: "all" | "summary" | "details";
}) {
  const showSummary = section === "all" || section === "summary";
  const showDetails = section === "all" || section === "details";

  const [summary, setSummary] = useState<AiUsageSummary | null>(null);
  const [daily, setDaily] = useState<AiUsageDay[] | null>(null);
  const [range, setRange] = useState(30);
  const [retry, setRetry] = useState(0);
  const [failed, setFailed] = useState(false);
  const [dailyFailed, setDailyFailed] = useState(false);
  const [buyOpen, setBuyOpen] = useState(false);
  const [topupConfig, setTopupConfig] = useState<AiCreditTopupConfig | null>(null);
  const [topupOrders, setTopupOrders] = useState<AiCreditTopupOrder[]>([]);

  useEffect(() => {
    const controller = new AbortController();
    if (showSummary) {
      void tenantAiUsageService.summary(controller.signal).then(
        (data) => { if (!controller.signal.aborted) { setSummary(data); setFailed(false); } },
        () => { if (!controller.signal.aborted) { setSummary(null); setFailed(true); } },
      );
      void tenantAiTopupService.getConfig(tenantId, controller.signal).then(
        (cfg) => { if (!controller.signal.aborted) setTopupConfig(cfg); },
        () => { if (!controller.signal.aborted) setTopupConfig(null); },
      );
    }
    if (showDetails) {
      void tenantAiTopupService.listOrders(tenantId, controller.signal).then(
        (list) => { if (!controller.signal.aborted) setTopupOrders(list); },
        () => { if (!controller.signal.aborted) setTopupOrders([]); },
      );
    }
    return () => controller.abort();
  }, [tenantId, refreshKey, retry, showSummary, showDetails]);

  useEffect(() => {
    if (!showDetails) return;
    const controller = new AbortController();
    void tenantAiUsageService.daily(range, controller.signal).then(
      (data) => { if (!controller.signal.aborted) { setDaily(data); setDailyFailed(false); } },
      () => { if (!controller.signal.aborted) { setDaily(null); setDailyFailed(true); } },
    );
    return () => controller.abort();
  }, [range, refreshKey, retry, showDetails]);

  const limit = summary?.effective_limit_micro_credits;
  const used = summary?.quota_tracked_micro_credits ?? 0;
  const fraction = limit == null ? null : limit === 0 ? 1 : used / limit;
  const progressColor = fraction === null || fraction < 0.8 ? "bg-emerald-400"
    : fraction < 1 ? "bg-amber-400" : "bg-rose-400";
  const points = daily?.map((entry) => ({ ...entry, credits: entry.micro_credits / 1_000_000 }));

  return (
    <section
      id={showSummary ? "ai-usage" : "ai-usage-history"}
      aria-labelledby={showSummary ? "ai-usage-title" : "ai-usage-history-title"}
      className="scroll-mt-6 rounded-2xl border border-[#1f212e]/80 bg-[#12131a] shadow-sm"
    >
      {showSummary && (
        <header className="flex flex-wrap items-center justify-between gap-3 border-b border-[#1f212e]/80 px-4 py-4 sm:px-6">
          <div className="flex items-center gap-3">
            <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg border border-white/10 bg-[#161822] text-white">
              <Activity className="h-4 w-4 text-white" aria-hidden />
            </span>
            <h2 id="ai-usage-title" className="text-sm font-semibold text-white">AI usage</h2>
            {summary && <span className="rounded-full border border-[#1f212e] bg-[#161822] px-2.5 py-0.5 text-xs text-slate-300">
              {summary.enforcement_enabled ? "Quota enforced" : "Monitoring only"}
            </span>}
          </div>
          <div className="flex items-center gap-3">
            {summary && <p className="text-xs text-slate-400">Updated {updatedAt.format(parseUtcDate(summary.as_of))}</p>}
            {!summary?.unlimited && topupConfig && (
              <button
                type="button"
                disabled={!topupConfig.eligibleToPurchase}
                title={
                  topupConfig.eligibleToPurchase
                    ? "Buy additional AI credits for this billing period"
                    : (topupConfig.ineligibleReason && INELIGIBLE_LABELS[topupConfig.ineligibleReason]) ||
                      "Not eligible to purchase add-on credits"
                }
                onClick={() => setBuyOpen(true)}
                className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-3.5 py-1.5 text-xs font-semibold text-white transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:bg-slate-800 disabled:text-slate-500 cursor-pointer"
              >
                <Plus className="h-3.5 w-3.5" aria-hidden /> Buy AI credits
              </button>
            )}
          </div>
        </header>
      )}
      <div className="space-y-5 p-4 sm:p-6">
        {showSummary && failed && <div role="alert" className="flex flex-wrap items-center gap-3 text-sm text-amber-200">
          AI usage is temporarily unavailable.
          <button type="button" onClick={() => { setFailed(false); setDailyFailed(false); setRetry((value) => value + 1); }}
            className="inline-flex items-center gap-1.5 rounded-md border border-slate-600 px-2.5 py-1.5 text-slate-100 hover:bg-slate-800">
            <RefreshCw className="size-3" aria-hidden /> Retry
          </button>
        </div>}
        {showSummary && !summary && !failed && <p role="status" className="text-sm text-slate-400">Loading current-period usage…</p>}
        {showSummary && summary && <>
          <div className="space-y-2">
            <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
              <div>
                <p className="text-xs font-medium text-slate-400">AI credits used this period</p>
                <p className="text-2xl font-semibold tabular-nums text-white">
                  {formatCredits(used)}
                  <span className="ml-2 text-sm font-normal text-slate-400">
                    {limit == null ? "Unlimited" : `/ ${formatCredits(limit)}`}
                  </span>
                </p>
              </div>
              <div className="text-right">
                {limit != null && (
                  <p className="text-xs font-medium tabular-nums text-emerald-300">
                    {formatCredits(Math.max(0, limit - used))} remaining
                  </p>
                )}
                {summary.current_period_start && summary.current_period_end && (
                  <p className="text-xs text-slate-400">
                    {periodDay.format(parseUtcDate(summary.current_period_start))} –{" "}
                    {periodDay.format(parseUtcDate(summary.current_period_end))}
                  </p>
                )}
              </div>
            </div>
            {fraction !== null && <div role="progressbar" aria-label="AI credits used" aria-valuemin={0}
              aria-valuemax={100} aria-valuenow={Math.round(Math.min(fraction, 1) * 100)}
              aria-valuetext={`${percentage.format(fraction)} of the credit limit`}
              className="h-2 overflow-hidden rounded-full bg-slate-800">
              <div className={`h-full rounded-full ${progressColor}`} style={{ width: `${Math.min(fraction, 1) * 100}%` }} />
            </div>}
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-400">
              {summary.base_limit_micro_credits != null && <span>Plan {formatCredits(summary.base_limit_micro_credits)}</span>}
              {(summary.topup_granted_micro_credits ?? 0) > 0 && (
                <span className="text-indigo-300">
                  Top-up +{formatCredits(summary.topup_granted_micro_credits ?? 0)}
                  {summary.current_period_end
                    ? ` (valid until ${periodDay.format(parseUtcDate(summary.current_period_end))})`
                    : ""}
                </span>
              )}
              {topupConfig && !topupConfig.eligibleToPurchase && topupConfig.ineligibleReason && (
                <span className="text-amber-300">
                  {INELIGIBLE_LABELS[topupConfig.ineligibleReason] ?? topupConfig.ineligibleReason}
                </span>
              )}
              {summary.admin_adjustment_micro_credits !== 0 &&
                <span>Adjustment {summary.admin_adjustment_micro_credits > 0 ? "+" : ""}{formatCredits(summary.admin_adjustment_micro_credits)}</span>}
              {fraction !== null && fraction >= 0.8 && <span className="text-amber-200">
                {fraction < 1 ? "Approaching the credit limit" : summary.enforcement_enabled ? "Credit limit reached" : "Reached the reference limit"}
              </span>}
            </div>
          </div>
        </>}
        {showDetails && (
        <div className={showSummary ? "border-t border-slate-800 pt-4" : ""}>
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 id="ai-usage-history-title" className="text-sm font-semibold text-white">Daily usage</h3>
              <p className="mt-0.5 text-xs text-slate-400">Rolling {range}-day credit usage across billing periods</p>
            </div>
            <div className="flex gap-1" aria-label="Chart timeframe">
              {[14, 30].map((choice) => <button key={choice} type="button" aria-pressed={range === choice}
                className={`rounded-lg px-2.5 py-1.5 text-xs cursor-pointer ${range === choice ? "bg-indigo-500/20 text-indigo-200" : "text-slate-400 hover:bg-white/5"}`}
                onClick={() => { if (choice !== range) { setDaily(null); setDailyFailed(false); setRange(choice); } }}>
                {choice} days
              </button>)}
            </div>
          </div>
          {dailyFailed ? <p role="alert" className="text-sm text-amber-200">Usage history could not be loaded.</p>
            : !points ? <p role="status" className="text-sm text-slate-400">Loading usage history…</p>
            : points.every((entry) => entry.credits === 0) ? <p className="py-3 text-sm text-slate-400">No measured credits in this range.</p>
            : <div className="h-44 min-w-0">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart data={points} accessibilityLayer margin={{ top: 8, right: 4, left: 0, bottom: 0 }}>
                  <CartesianGrid vertical={false} stroke="#273243" strokeDasharray="3 3" />
                  <XAxis dataKey="date_utc" tickFormatter={(value: string) => chartDay.format(new Date(value))}
                    minTickGap={30} tick={{ fill: "#94a3b8", fontSize: 10 }} axisLine={false} tickLine={false} />
                  <YAxis width={49} tick={{ fill: "#94a3b8", fontSize: 10 }} axisLine={false} tickLine={false} />
                  <Tooltip cursor={{ fill: "#1e293b" }} contentStyle={{ background: "#101218", borderColor: "#334155", color: "#fff" }}
                    labelFormatter={(value) => String(value)} formatter={(value) => [credits.format(Number(value)), "Credits"]} />
                  <Bar dataKey="credits" fill="#6366f1" radius={[3, 3, 0, 0]} isAnimationActive={false} />
                </BarChart>
              </ResponsiveContainer>
            </div>}
        </div>
        )}
        {showDetails && topupOrders.length > 0 && (
          <div className="border-t border-slate-800 pt-4">
            <h3 className="mb-2.5 text-sm font-semibold text-white">Recent AI credit top-ups</h3>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-slate-800 text-slate-400">
                  <tr>
                    <th className="py-2 pr-3 font-medium">Order</th>
                    <th className="py-2 pr-3 font-medium">Credits</th>
                    <th className="py-2 pr-3 font-medium">Amount</th>
                    <th className="py-2 pr-3 font-medium">Valid until</th>
                    <th className="py-2 pr-3 font-medium">Status</th>
                    <th className="py-2 text-right font-medium">Created</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-800/70 text-slate-200">
                  {topupOrders.slice(0, 5).map((item) => {
                    const statusMeta = ORDER_STATUS_META[item.status] ?? {
                      label: item.status,
                      className: "bg-slate-700 text-slate-300",
                    };
                    const canResumePay =
                      item.status === "PENDING" &&
                      Boolean(item.checkoutUrl) &&
                      parseUtcDate(item.paymentExpiresAt).getTime() > Date.now();
                    return (
                      <tr key={item.id}>
                        <td className="py-2 pr-3 font-mono text-[11px] text-slate-300">{item.orderNumber}</td>
                        <td className="py-2 pr-3 tabular-nums">+{intFmt.format(item.creditsAmount)}</td>
                        <td className="py-2 pr-3 tabular-nums">{vndFmt.format(item.amountVnd)}</td>
                        <td className="py-2 pr-3 text-slate-400">
                          {periodDay.format(parseUtcDate(item.grantExpiresAtSnapshot))}
                        </td>
                        <td className="py-2 pr-3">
                          <div className="flex items-center gap-2">
                            <span
                              title={item.reviewReason ?? undefined}
                              className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${statusMeta.className}`}
                            >
                              {statusMeta.label}
                            </span>
                            {canResumePay && item.checkoutUrl && (
                              <a
                                href={item.checkoutUrl}
                                target="_blank"
                                rel="noopener noreferrer"
                                className="inline-flex items-center gap-0.5 text-[11px] font-medium text-indigo-300 hover:underline"
                              >
                                Pay <ArrowUpRight className="size-3" aria-hidden />
                              </a>
                            )}
                          </div>
                        </td>
                        <td className="py-2 text-right text-slate-400">
                          {updatedAt.format(parseUtcDate(item.createdAt))}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </div>
        )}
      </div>
      {showSummary && (
        <BuyAiCreditsModal
          tenantId={tenantId}
          open={buyOpen}
          onClose={() => setBuyOpen(false)}
          onCompleted={() => {
            setRetry((value) => value + 1);
            onCreditsPurchased?.();
          }}
        />
      )}
    </section>
  );
}
