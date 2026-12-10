"use client";

import { useEffect, useMemo, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Button, Card, DatePicker, Empty, Segmented, Select, Skeleton, Statistic, Table } from "antd";
import type { ColumnsType } from "antd/es/table";
import dayjs, { type Dayjs } from "dayjs";
import { Download } from "lucide-react";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { toast } from "@/components/ui/toast";
import { downloadBlob } from "@/lib/download";
import { conversationService, type TeamInboxItem } from "@/services/conversation.service";
import { membershipService, type Teammate } from "@/services/membership.service";
import {
  reportService,
  type ReportAgentPerformance,
  type ReportAutomation,
  type ReportBusyHours,
  type ReportDurationStat,
  type ReportOverview,
  type ReportQuery,
  type ReportResponseTimes,
  type ReportVolume,
} from "@/services/report.service";
import { useReportAccess } from "./use-report-access";
import { OutboundReport } from "./outbound-report";
import {
  BusyHoursHeatmap,
  KpiCard,
  RankedBarChart,
  ReportCard,
  SERIES_NEW,
  SERIES_RESOLVED,
  ViewToggle,
  VolumeChart,
} from "./report-charts";
import { formatCount, formatDuration, formatPercent, shiftDate, todayInZone } from "./report-format";
import { Avatar } from "@/components/ui/avatar";

const { RangePicker } = DatePicker;

type Preset = "7" | "30" | "90" | "custom";

type ReportTab = "support" | "outbound";

type ReportData = {
  overview: ReportOverview;
  volume: ReportVolume;
  automation: ReportAutomation;
  responseTimes: ReportResponseTimes;
  agents: ReportAgentPerformance[];
  busyHours: ReportBusyHours;
};

const CHANNEL_OPTIONS = [
  { label: "All channels", value: "" },
  { label: "Web widget", value: "WEB_WIDGET" },
  { label: "Telegram", value: "TELEGRAM" },
  { label: "Zalo Bot", value: "ZALO_BOT" },
  { label: "Facebook Messenger", value: "FB_MESSENGER" },
  { label: "Email", value: "EMAIL" },
];

const OUTBOUND_CHANNEL_OPTIONS = [
  { label: "All channels", value: "" },
  { label: "Email", value: "EMAIL" },
  { label: "Telegram", value: "TELEGRAM" },
];

const STATUS_LABELS: Record<string, string> = {
  PENDING_AGENT: "waiting",
  AGENT_HANDLED: "with agents",
  BOT_HANDLED: "with bot",
};

const HANDOFF_REASON_LABELS: Record<string, string> = {
  LOW_AI_CONFIDENCE: "Low AI confidence",
  USER_REQUESTED_AGENT: "Customer asked for an agent",
  WEBHOOK_ERROR: "Bot error",
  WEBHOOK_TIMEOUT: "Bot timeout",
  AGENT_TAKE_OVER: "Agent stepped in",
  CUSTOMER_NEW_MESSAGE: "Arrived needing an agent",
  AGENT_RETURN_TO_QUEUE: "Returned to queue",
};

const MAX_RANGE_DAYS = 366;

async function loadReports(query: ReportQuery): Promise<ReportData> {
  const [overview, volume, automation, responseTimes, agents, busyHours] = await Promise.all([
    reportService.getOverview(query),
    reportService.getVolume(query),
    reportService.getAutomation(query),
    reportService.getResponseTimes(query),
    reportService.getAgents(query),
    reportService.getBusyHours(query),
  ]);
  return { overview, volume, automation, responseTimes, agents, busyHours };
}

function DurationStatistic({ title, stat }: { title: string; stat: ReportDurationStat }) {
  return (
    <div className="rounded-xl border border-white/5 bg-white/[0.02] p-4">
      <Statistic
        title={<span className="text-xs text-slate-400">{title}</span>}
        value={formatDuration(stat.medianSeconds)}
        styles={{ content: { color: "#f0efec", fontWeight: 600, fontSize: 22 } }}
      />
      <div className="mt-1 text-xs text-slate-500">
        p90 {formatDuration(stat.p90Seconds)} · {formatCount(stat.sampleSize)} conversations
      </div>
    </div>
  );
}

export function ReportsPage() {
  const { canViewReports, canExportCsv } = useReportAccess();
  const tenantId = useActiveWorkspace();
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const tab: ReportTab = searchParams.get("tab") === "outbound" ? "outbound" : "support";

  const [preset, setPreset] = useState<Preset>("7");
  const [customRange, setCustomRange] = useState<[Dayjs, Dayjs] | null>(null);
  const [channelType, setChannelType] = useState("");
  const [inboxId, setInboxId] = useState("");
  const [agentId, setAgentId] = useState("");

  const [inboxes, setInboxes] = useState<TeamInboxItem[]>([]);
  const [teammates, setTeammates] = useState<Teammate[]>([]);
  const [result, setResult] = useState<{ key: string; data: ReportData | null; error: string | null } | null>(null);
  const [volumeView, setVolumeView] = useState<"chart" | "table">("chart");
  const [heatmapView, setHeatmapView] = useState<"chart" | "table">("chart");
  const [exporting, setExporting] = useState<"agents" | "volume" | null>(null);

  const query: ReportQuery | null = useMemo(() => {
    const filters = {
      tz: timezone,
      channelType: channelType || undefined,
      inboxId: inboxId || undefined,
      agentId: agentId || undefined,
    };
    if (preset === "custom") {
      if (!customRange) return null;
      return { ...filters, from: customRange[0].format("YYYY-MM-DD"), to: customRange[1].format("YYYY-MM-DD") };
    }
    const to = todayInZone(timezone);
    return { ...filters, from: shiftDate(to, -(Number(preset) - 1)), to };
  }, [preset, customRange, timezone, channelType, inboxId, agentId]);

  const queryKey = query && tenantId && tab === "support" ? `${tenantId}|${JSON.stringify(query)}` : null;

  const outboundChannel = OUTBOUND_CHANNEL_OPTIONS.some((o) => o.value === channelType) ? channelType : "";
  const outboundQuery: ReportQuery | null = useMemo(() => {
    if (!query || !tenantId) return null;
    return { from: query.from, to: query.to, tz: query.tz, inboxId: query.inboxId, channelType: outboundChannel || undefined };
  }, [query, tenantId, outboundChannel]);

  const changeTab = (next: ReportTab) => {
    const params = new URLSearchParams(searchParams.toString());
    if (next === "outbound") params.set("tab", "outbound");
    else params.delete("tab");
    const search = params.toString();
    router.replace(search ? `${pathname}?${search}` : pathname, { scroll: false });
  };

  useEffect(() => {
    if (!canViewReports || !tenantId) return;
    conversationService.getInboxesByTenant(tenantId).then(setInboxes).catch(() => setInboxes([]));
    membershipService.getTeammates(tenantId).then(setTeammates).catch(() => setTeammates([]));
  }, [canViewReports, tenantId]);

  useEffect(() => {
    if (!canViewReports || !query || !queryKey) return;
    let cancelled = false;
    loadReports(query)
      .then((loaded) => {
        if (!cancelled) setResult({ key: queryKey, data: loaded, error: null });
      })
      .catch((err) => {
        console.error("Failed to load reports", err);
        if (!cancelled) {
          setResult((previous) => ({
            key: queryKey,
            data: previous?.data ?? null,
            error: "Could not load reports. Try again in a moment.",
          }));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [canViewReports, query, queryKey]);

  const data = result?.data ?? null;
  const isLoading = queryKey !== null && result?.key !== queryKey;
  const error = result?.key === queryKey ? result.error : null;

  const handleExport = async (report: "agents" | "volume") => {
    if (!query) return;
    setExporting(report);
    try {
      const blob = await reportService.downloadCsv(report, query);
      downloadBlob(blob, `report-${report}-${query.from}-to-${query.to}.csv`);
    } catch (err) {
      console.error("Failed to export report", err);
      toast.error("Failed to export CSV");
    } finally {
      setExporting(null);
    }
  };

  if (!canViewReports) {
    return (
      <div className="flex flex-1 items-center justify-center p-6">
        <Empty description="You don't have access to reports in this workspace." />
      </div>
    );
  }

  const csvButton = (report: "agents" | "volume") =>
    canExportCsv ? (
      <Button
        size="small"
        icon={<Download size={14} />}
        loading={exporting === report}
        onClick={() => handleExport(report)}
      >
        Export CSV
      </Button>
    ) : null;

  const agentColumns: ColumnsType<ReportAgentPerformance> = [
    {
      title: "Agent",
      key: "agent",
      render: (_, row) => (
        <div className="flex items-center gap-3">
          <Avatar src={row.avatarUrl} name={row.name || row.email} seed={row.agentId} size={28} />
          <div className="min-w-0">
            <div className="truncate text-white">{row.name || row.agentId}</div>
            {row.email && <div className="truncate text-xs text-slate-500">{row.email}</div>}
          </div>
        </div>
      ),
    },
    {
      title: "Assigned",
      dataIndex: "assigned",
      key: "assigned",
      align: "right",
      sorter: (a, b) => a.assigned - b.assigned,
    },
    {
      title: "Resolved",
      dataIndex: "resolved",
      key: "resolved",
      align: "right",
      sorter: (a, b) => a.resolved - b.resolved,
      defaultSortOrder: "descend",
    },
    {
      title: "Transferred away",
      dataIndex: "transferredAway",
      key: "transferredAway",
      align: "right",
      sorter: (a, b) => a.transferredAway - b.transferredAway,
    },
    {
      title: "Median first response",
      key: "firstResponse",
      align: "right",
      sorter: (a, b) => (a.medianFirstResponseSeconds ?? Infinity) - (b.medianFirstResponseSeconds ?? Infinity),
      render: (_, row) => (
        <span>
          {formatDuration(row.medianFirstResponseSeconds)}
          {row.firstResponseSampleSize > 0 && (
            <span className="ml-1 text-xs text-slate-500">({row.firstResponseSampleSize})</span>
          )}
        </span>
      ),
    },
  ];

  const filters = (
    <div className="mb-5 flex flex-wrap items-center gap-2">
      <Select<Preset>
        value={preset}
        onChange={setPreset}
        style={{ width: 150 }}
        options={[
          { label: "Last 7 days", value: "7" },
          { label: "Last 30 days", value: "30" },
          { label: "Last 90 days", value: "90" },
          { label: "Custom range", value: "custom" },
        ]}
      />
      {preset === "custom" && (
        <RangePicker
          value={customRange}
          onChange={(range) => setCustomRange(range && range[0] && range[1] ? [range[0], range[1]] : null)}
          disabledDate={(current, info) => {
            if (current.isAfter(dayjs(), "day")) return true;
            const from = info?.from;
            return !!from && Math.abs(current.diff(from, "day")) >= MAX_RANGE_DAYS;
          }}
        />
      )}
      {tab === "outbound" ? (
        <Select value={outboundChannel} onChange={setChannelType} style={{ width: 180 }} options={OUTBOUND_CHANNEL_OPTIONS} />
      ) : (
        <Select value={channelType} onChange={setChannelType} style={{ width: 180 }} options={CHANNEL_OPTIONS} />
      )}
      <Select
        value={inboxId}
        onChange={setInboxId}
        style={{ width: 180 }}
        options={[{ label: "All inboxes", value: "" }, ...inboxes.map((i) => ({ label: i.name, value: i.id }))]}
      />
      {tab === "support" && (
        <Select
          value={agentId}
          onChange={setAgentId}
          style={{ width: 180 }}
          showSearch
          optionFilterProp="label"
          options={[{ label: "All agents", value: "" }, ...teammates.map((t) => ({ label: t.name || t.email, value: t.id }))]}
        />
      )}
    </div>
  );

  const header = (
    <div className="mb-4 flex flex-wrap items-end justify-between gap-2">
      <div>
        <h1 className="text-xl font-semibold text-white">Reports</h1>
        <p className="mt-1 text-xs text-slate-500">
          {tab === "outbound"
            ? "Delivery, replies and unsubscribes for campaigns that started sending in this period."
            : "Support volume, bot handoffs, response times and team performance. Conversations created before reporting was enabled are not included."}
        </p>
      </div>
      <div className="flex items-center gap-3">
        <Segmented<ReportTab>
          value={tab}
          onChange={changeTab}
          options={[
            { label: "Support", value: "support" },
            { label: "Outbound", value: "outbound" },
          ]}
        />
        <span className="text-xs text-slate-500">Times in {timezone}</span>
      </div>
    </div>
  );

  if (tab === "outbound") {
    return (
      <div className="flex-1 overflow-y-auto p-6">
        {header}
        {filters}
        <OutboundReport query={outboundQuery} canExportCsv={canExportCsv} />
      </div>
    );
  }

  if (!data) {
    return (
      <div className="flex-1 overflow-y-auto p-6">
        {header}
        {filters}
        {error && <Alert type="error" showIcon title={error} className="mb-4" />}
        {preset === "custom" && !customRange ? (
          <Empty description="Pick a date range to see reports." />
        ) : (
          <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
            {Array.from({ length: 4 }, (_, i) => (
              <Card key={i}>
                <Skeleton active paragraph={{ rows: 2 }} />
              </Card>
            ))}
          </div>
        )}
      </div>
    );
  }

  const { overview, volume, automation, responseTimes, agents, busyHours } = data;
  const openTotal = Object.values(overview.openByStatus).reduce((sum, n) => sum + n, 0);
  const openBreakdown = Object.entries(overview.openByStatus)
    .sort((a, b) => b[1] - a[1])
    .map(([status, count]) => `${formatCount(count)} ${STATUS_LABELS[status] || status.toLowerCase()}`)
    .join(" · ");
  const reasons = Object.entries(automation.handoffReasons)
    .map(([reason, value]) => ({ label: HANDOFF_REASON_LABELS[reason] || reason, value }))
    .sort((a, b) => b.value - a.value);

  return (
    <div className="flex-1 overflow-y-auto p-6">
      {header}
      {filters}
      {error && <Alert type="error" showIcon title={error} className="mb-4" />}

      <div className={["space-y-4 transition-opacity", isLoading ? "opacity-50" : "opacity-100"].join(" ")}>
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-4">
          <KpiCard
            title="New conversations"
            value={overview.newConversations}
            delta={{ current: overview.newConversations, previous: overview.previousNewConversations }}
            trend={volume.days.map((d) => d.newConversations)}
            trendColor={SERIES_NEW}
          />
          <KpiCard
            title="Resolved"
            value={overview.resolvedConversations}
            delta={{
              current: overview.resolvedConversations,
              previous: overview.previousResolvedConversations,
              upIsGood: true,
            }}
            trend={volume.days.map((d) => d.resolvedConversations)}
            trendColor={SERIES_RESOLVED}
          />
          <KpiCard
            title="Open right now"
            value={openTotal}
            detail={<span className="text-slate-500">{openBreakdown || "Nothing open"}</span>}
          />
          <KpiCard
            title="Resolved by bot"
            value={formatPercent(automation.botResolutionRate)}
            detail={
              <span className="text-slate-500">
                {formatCount(automation.botResolved)} of {formatCount(automation.newConversations)} new ·{" "}
                {formatPercent(automation.handoffRate)} handed off
              </span>
            }
          />
        </div>

        <ReportCard
          title="Conversation volume"
          description="New conversations and resolutions per day."
          extra={
            <div className="flex items-center gap-2">
              <ViewToggle value={volumeView} onChange={setVolumeView} />
              {csvButton("volume")}
            </div>
          }
        >
          <VolumeChart days={volume.days} view={volumeView} />
        </ReportCard>

        <div className="grid gap-4 xl:grid-cols-2">
          <ReportCard title="Response times" description="Median for new conversations in this period, with the 90th percentile.">
            <div className="grid gap-3 sm:grid-cols-2">
              <DurationStatistic title="First response" stat={responseTimes.firstResponse} />
              <DurationStatistic title="Wait for assignment" stat={responseTimes.waitForAssignment} />
              <DurationStatistic title="Time to resolve" stat={responseTimes.resolution} />
              <div className="rounded-xl border border-white/5 bg-white/[0.02] p-4">
                <Statistic
                  title={<span className="text-xs text-slate-400">Reopened after resolving</span>}
                  value={formatPercent(responseTimes.reopenRate)}
                  styles={{ content: { color: "#f0efec", fontWeight: 600, fontSize: 22 } }}
                />
                <div className="mt-1 text-xs text-slate-500">
                  {formatCount(responseTimes.reopenedConversations)} of {formatCount(responseTimes.resolvedConversations)}{" "}
                  resolved
                </div>
              </div>
            </div>
          </ReportCard>

          <ReportCard title="Why conversations reached an agent" description="First handoff reason for new conversations.">
            {reasons.length > 0 ? (
              <RankedBarChart rows={reasons} />
            ) : (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No handoffs in this period" />
            )}
          </ReportCard>
        </div>

        <ReportCard
          title="Team performance"
          description="Assignments and resolutions in this period, and each agent's median first response."
          extra={csvButton("agents")}
        >
          <Table
            size="middle"
            rowKey="agentId"
            columns={agentColumns}
            dataSource={agents}
            pagination={agents.length > 20 ? { pageSize: 20, size: "small" } : false}
            locale={{ emptyText: "No agent activity in this period" }}
          />
        </ReportCard>

        <ReportCard
          title="Busiest hours"
          description={`New conversations by weekday and hour, ${busyHours.timezone}.`}
          extra={<ViewToggle value={heatmapView} onChange={setHeatmapView} />}
        >
          <BusyHoursHeatmap matrix={busyHours.newConversationsByWeekdayAndHour} view={heatmapView} />
        </ReportCard>
      </div>
    </div>
  );
}
