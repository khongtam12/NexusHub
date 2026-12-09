"use client";

import { useEffect, useMemo, useState } from "react";
import { Segmented } from "antd";
import { LineChartOutlined } from "@ant-design/icons";
import { KpiCard } from "@/features/dashboard/reports/report-charts";
import { formatDuration, shiftDate, todayInZone } from "@/features/dashboard/reports/report-format";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { PERMISSIONS } from "@/constants/permission-keys";
import { reportService, type ReportAgentPerformance, type ReportQuery } from "@/services/report.service";
import type { WorkspaceResponse } from "@/services/workspace.service";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";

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
  const { can } = usePermissions();
  const plan = useSubscriptionEntitlements();
  const canAccessReports = can(PERMISSIONS.reports.access);
  const planIncludesReports = !plan.loading && plan.hasFeature("REPORTING");
  const canFetchPerformance = canAccessReports && planIncludesReports;

  const timezone = useWorkspaceTimezone();
  const [days, setDays] = useState(7);
  const [result, setResult] = useState<PerformanceResult | null>(null);

  const workspaceName = workspaces?.find((w) => w.id === tenantId)?.name;
  const range = useMemo(() => periods(days, timezone), [days, timezone]);
  const key = tenantId ? `${tenantId}|${days}|${timezone}` : null;

  useEffect(() => {
    if (!key || !canFetchPerformance) return;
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
  }, [key, range, canFetchPerformance]);

  if (!canAccessReports || (!plan.loading && !planIncludesReports)) {
    return null;
  }

  const loaded = result && result.key === key ? result : null;
  const current = loaded?.current;
  const previous = loaded?.previous;
  const medianNow = current?.medianFirstResponseSeconds ?? null;
  const medianBefore = previous?.medianFirstResponseSeconds ?? null;

  return (
    <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-5 shadow-sm">
      <div className="flex flex-wrap items-center justify-between gap-4">
        <div>
          <div className="flex items-center gap-2">
            <LineChartOutlined className="text-xs text-white" />
            <h2 className="text-sm font-bold text-white tracking-tight">
              Performance{workspaceName ? ` in ${workspaceName}` : ""}
            </h2>
          </div>
          <p className="text-xs text-slate-400 mt-0.5">
            Your key activity and response metrics in the current workspace compared with previous period.
          </p>
        </div>

        <Segmented
          size="middle"
          value={days}
          options={RANGES}
          onChange={(value) => setDays(Number(value))}
          className="bg-[#0d0e12] border border-white/5 text-xs text-slate-300"
        />
      </div>

      <div>
        {!tenantId ? (
          <div className="rounded-xl border border-dashed border-white/10 bg-[#0d0e12] p-8 text-center text-xs text-slate-500">
            Select a workspace to view your performance metrics.
          </div>
        ) : !loaded ? (
          <div className="flex items-center justify-center gap-2 py-10 text-xs text-slate-500">
            <div className="h-4 w-4 animate-spin rounded-full border-2 border-indigo-500 border-t-transparent" />
            <span>Loading performance metrics...</span>
          </div>
        ) : loaded.failed || !current ? (
          <div className="rounded-xl border border-white/5 bg-[#0d0e12] p-6 text-center text-xs text-slate-400">
            Performance metrics are not available for this workspace yet.
          </div>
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
