"use client";

import { useEffect, useState } from "react";
import { Activity, ArrowUpRight, RefreshCw } from "lucide-react";
import { Bar, BarChart, CartesianGrid, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { tenantAiUsageService, type AiUsageDay, type AiUsageSummary } from "@/services/tenant-ai-usage.service";

const credits = new Intl.NumberFormat("en", { minimumFractionDigits: 2, maximumFractionDigits: 2 });
const percentage = new Intl.NumberFormat("en", { style: "percent", maximumFractionDigits: 0 });
const periodDay = new Intl.DateTimeFormat("en", { month: "short", day: "numeric" });
const chartDay = new Intl.DateTimeFormat("en", { month: "short", day: "numeric", timeZone: "UTC" });
const updatedAt = new Intl.DateTimeFormat("en", { dateStyle: "medium", timeStyle: "short" });

function formatCredits(micro: number) {
  return credits.format(micro / 1_000_000);
}

export function AiUsageOverviewCard({ refreshKey }: { refreshKey: number }) {
  const [summary, setSummary] = useState<AiUsageSummary | null>(null);
  const [daily, setDaily] = useState<AiUsageDay[] | null>(null);
  const [range, setRange] = useState(30);
  const [retry, setRetry] = useState(0);
  const [failed, setFailed] = useState(false);
  const [dailyFailed, setDailyFailed] = useState(false);

  useEffect(() => {
    const controller = new AbortController();
    void tenantAiUsageService.summary(controller.signal).then(
      (data) => { if (!controller.signal.aborted) { setSummary(data); setFailed(false); } },
      () => { if (!controller.signal.aborted) { setSummary(null); setFailed(true); } },
    );
    return () => controller.abort();
  }, [refreshKey, retry]);

  useEffect(() => {
    const controller = new AbortController();
    void tenantAiUsageService.daily(range, controller.signal).then(
      (data) => { if (!controller.signal.aborted) { setDaily(data); setDailyFailed(false); } },
      () => { if (!controller.signal.aborted) { setDaily(null); setDailyFailed(true); } },
    );
    return () => controller.abort();
  }, [range, refreshKey, retry]);

  const limit = summary?.effective_limit_micro_credits;
  const used = summary?.quota_tracked_micro_credits ?? 0;
  const fraction = limit == null ? null : limit === 0 ? 1 : used / limit;
  const progressColor = fraction === null || fraction < 0.8 ? "bg-emerald-400"
    : fraction < 1 ? "bg-amber-400" : "bg-rose-400";
  const points = daily?.map((entry) => ({ ...entry, credits: entry.micro_credits / 1_000_000 }));

  return (
    <section id="ai-usage" aria-labelledby="ai-usage-title" className="scroll-mt-6 rounded-2xl border border-slate-800 bg-[#101218]">
      <header className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-800 px-4 py-4 sm:px-6">
        <div className="flex items-center gap-2.5">
          <Activity className="size-4 text-sky-300" aria-hidden />
          <h2 id="ai-usage-title" className="text-sm font-semibold text-white">AI usage</h2>
          {summary && <span className="rounded-full bg-slate-800 px-2.5 py-1 text-xs text-slate-200">
            {summary.enforcement_enabled ? "Quota enforced" : "Monitoring only"}
          </span>}
        </div>
        {summary && <p className="text-xs text-slate-400">Updated {updatedAt.format(new Date(summary.as_of))}</p>}
      </header>
      <div className="space-y-5 p-4 sm:p-6">
        {failed && <div role="alert" className="flex flex-wrap items-center gap-3 text-sm text-amber-200">
          AI usage is temporarily unavailable.
          <button type="button" onClick={() => { setFailed(false); setDailyFailed(false); setRetry((value) => value + 1); }}
            className="inline-flex items-center gap-1.5 rounded-md border border-slate-600 px-2.5 py-1.5 text-slate-100 hover:bg-slate-800">
            <RefreshCw className="size-3" aria-hidden /> Retry
          </button>
        </div>}
        {!summary && !failed && <p role="status" className="text-sm text-slate-400">Loading current-period usage…</p>}
        {summary && <>
          <div className="space-y-2">
            <div className="flex flex-wrap items-baseline justify-between gap-x-4 gap-y-1">
              <div>
                <p className="text-xs font-medium text-slate-400">Credits counted toward quota</p>
                <p className="text-2xl font-semibold tabular-nums text-white">
                  {formatCredits(used)}
                  <span className="ml-2 text-sm font-normal text-slate-400">
                    {limit == null ? "Unlimited" : `/ ${formatCredits(limit)}`}
                  </span>
                </p>
              </div>
              {summary.current_period_start && summary.current_period_end &&
                <p className="text-xs text-slate-400">
                  {periodDay.format(new Date(summary.current_period_start))} – {periodDay.format(new Date(summary.current_period_end))}
                </p>}
            </div>
            {fraction !== null && <div role="progressbar" aria-label="AI credits used" aria-valuemin={0}
              aria-valuemax={100} aria-valuenow={Math.round(Math.min(fraction, 1) * 100)}
              aria-valuetext={`${percentage.format(fraction)} of the credit limit`}
              className="h-2 overflow-hidden rounded-full bg-slate-800">
              <div className={`h-full rounded-full ${progressColor}`} style={{ width: `${Math.min(fraction, 1) * 100}%` }} />
            </div>}
            <div className="flex flex-wrap items-center gap-x-4 gap-y-1 text-xs text-slate-400">
              {summary.base_limit_micro_credits != null && <span>Plan {formatCredits(summary.base_limit_micro_credits)}</span>}
              {summary.admin_adjustment_micro_credits !== 0 &&
                <span>Adjustment {summary.admin_adjustment_micro_credits > 0 ? "+" : ""}{formatCredits(summary.admin_adjustment_micro_credits)}</span>}
              <span>Indexing {formatCredits(summary.indexing_observed_micro_credits)} observed credits</span>
              {fraction !== null && fraction >= 0.8 && <span className="text-amber-200">
                {fraction < 1 ? "Approaching the credit limit" : summary.enforcement_enabled ? "Credit limit reached" : "Reached the reference limit"}
              </span>}
              {!summary.unlimited && <a href="#available-subscription-plans" className="ml-auto inline-flex items-center gap-1 text-sky-300 hover:underline">
                View plans <ArrowUpRight className="size-3" aria-hidden />
              </a>}
            </div>
          </div>
        </>}
        <div className="border-t border-slate-800 pt-4">
          <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
            <div>
              <h3 className="text-sm font-semibold text-white">Daily usage</h3>
              <p className="mt-0.5 text-xs text-slate-400">Rolling {range}-day credit usage across billing periods</p>
            </div>
            <div className="flex gap-1" aria-label="Chart timeframe">
              {[14, 30].map((choice) => <button key={choice} type="button" aria-pressed={range === choice}
                className={`rounded-md px-2.5 py-1.5 text-xs ${range === choice ? "bg-sky-400/15 text-sky-200" : "text-slate-400 hover:bg-slate-800"}`}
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
                  <Bar dataKey="credits" fill="#38bdf8" radius={[3, 3, 0, 0]} isAnimationActive={false} />
                </BarChart>
              </ResponsiveContainer>
            </div>}
        </div>
      </div>
    </section>
  );
}
