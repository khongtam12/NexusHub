"use client";

import { useEffect, useMemo, useState } from "react";
import { Segmented } from "antd";
import { KpiCard } from "@/features/dashboard/reports/report-charts";
import { formatDuration, shiftDate, todayInZone } from "@/features/dashboard/reports/report-format";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { reportService, type ReportAgentPerformance, type ReportQuery } from "@/services/report.service";
import type { WorkspaceResponse } from "@/services/workspace.service";
import { getActiveTenantTimezone } from "@/utils/timezone";

const RANGES = [
  { value: 7, label: "7 days" },
  { value: 30, label: "30 days" },
  { value: 90, label: "90 days" },
];

interface PerformanceResult {
  key: string;
  current: ReportAgentPerformance | null;
  previous: ReportAgentPerformance | null;
  failed: boolean;
}

function periods(days: number, timezone: string): { current: ReportQuery; previous: ReportQuery } {
  const to = todayInZone(timezone);
  const from = shiftDate(to, -(days - 1));
  const previousTo = shiftDate(from, -1);
  return {
    current: { from, to, tz: timezone },
    previous: { from: shiftDate(previousTo, -(days - 1)), to: previousTo, tz: timezone },
  };
}

export function ProfilePerformanceSection({ workspaces }: { workspaces: WorkspaceResponse[] | null }) {
  const tenantId = useActiveWorkspace();
  const timezone = getActiveTenantTimezone();
  const [days, setDays] = useState(7);
  const [result, setResult] = useState<PerformanceResult | null>(null);

  const workspaceName = workspaces?.find((w) => w.id === tenantId)?.name;
  const range = useMemo(() => periods(days, timezone), [days, timezone]);
  const key = tenantId ? `${tenantId}|${days}|${timezone}` : null;

  useEffect(() => {
    if (!key) return;
    let cancelled = false;
    Promise.all([reportService.getMyPerformance(range.current), reportService.getMyPerformance(range.previous)])
      .then(([current, previous]) => {
        if (!cancelled) setResult({ key, current, previous, failed: false });
      })
      .catch(() => {
        if (!cancelled) setResult({ key, current: null, previous: null, failed: true });
      });
    return () => {
      cancelled = true;
    };
  }, [key, range]);

  const loaded = result && result.key === key ? result : null;
  const current = loaded?.current;
  const previous = loaded?.previous;
  const medianNow = current?.medianFirstResponseSeconds ?? null;
  const medianBefore = previous?.medianFirstResponseSeconds ?? null;

  return (
    <section className="rounded-xl border border-[#1e202c] bg-[#0d0e12] p-6">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <h2 className="text-base font-semibold text-white">
            Performance{workspaceName ? ` in ${workspaceName}` : ""}
          </h2>
          <p className="mt-1 text-sm text-slate-400">Your activity in the current workspace, compared with the previous period.</p>
        </div>
        <Segmented
          size="small"
          value={days}
          options={RANGES}
          onChange={(value) => setDays(Number(value))}
        />
      </div>

      <div className="mt-6">
        {!tenantId ? (
          <p className="text-sm text-slate-400">Select a workspace to see your performance.</p>
        ) : !loaded ? (
          <p className="text-sm text-slate-500">Loading...</p>
        ) : loaded.failed || !current ? (
          <p className="text-sm text-slate-400">Performance isn&apos;t available for this workspace.</p>
        ) : (
          <div className="grid gap-4 sm:grid-cols-2">
            <KpiCard
              title="Assigned"
              value={current.assigned}
              delta={previous ? { current: current.assigned, previous: previous.assigned, upIsGood: true } : undefined}
            />
            <KpiCard
              title="Resolved"
              value={current.resolved}
              delta={previous ? { current: current.resolved, previous: previous.resolved, upIsGood: true } : undefined}
            />
            <KpiCard
              title="Transferred away"
              value={current.transferredAway}
              delta={
                previous
                  ? { current: current.transferredAway, previous: previous.transferredAway, upIsGood: false }
                  : undefined
              }
            />
            <KpiCard
              title="Median first response"
              value={formatDuration(medianNow)}
              delta={
                medianNow !== null && medianBefore !== null
                  ? { current: medianNow, previous: medianBefore, upIsGood: false }
                  : undefined
              }
              detail={
                current.firstResponseSampleSize > 0
                  ? `Based on ${current.firstResponseSampleSize} conversations`
                  : "No first replies in this period"
              }
            />
          </div>
        )}
      </div>
    </section>
  );
}
