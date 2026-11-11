"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Alert, Button, Card, Empty, Skeleton, Table, Tag } from "antd";
import type { ColumnsType } from "antd/es/table";
import { Download } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { downloadBlob } from "@/lib/download";
import {
  reportService,
  type OutboundReport as OutboundReportData,
  type OutboundReportCampaign,
  type OutboundReportTotals,
  type ReportQuery,
} from "@/services/report.service";
import type { CampaignStatus } from "@/services/outbound.service";
import { STATUS_COLORS } from "@/features/dashboard/outbound/outbound-labels";
import { KpiCard, RankedBarChart, ReportCard } from "./report-charts";
import { formatCount, formatDuration, formatPercent } from "./report-format";

const CHANNEL_LABELS: Record<string, string> = {
  EMAIL: "Email",
  TELEGRAM: "Telegram",
};

const CAMPAIGN_STATUS_LABELS: Record<string, string> = {
  SENDING: "Sending",
  SENT: "Sent",
  CANCELLED: "Cancelled",
  FAILED: "Failed",
};

const SKIP_REASON_LABELS: Record<string, string> = {
  NO_EMAIL: "No email address",
  UNSUBSCRIBED: "Unsubscribed from email",
  DUPLICATE_ADDRESS: "Duplicate address",
  NO_TELEGRAM_CHAT: "Never messaged the bot",
  MULTIPLE_TELEGRAM_IDENTITIES: "Several Telegram accounts",
};

type ChannelRow = OutboundReportTotals & { channel: string };

function reached(row: { sent: number; dispatched: number }) {
  return row.sent + row.dispatched;
}

function formatStartedAt(value: string | null, timeZone: string) {
  if (!value) return "-";
  try {
    return new Intl.DateTimeFormat("en-GB", { timeZone, dateStyle: "medium", timeStyle: "short" }).format(
      new Date(value)
    );
  } catch {
    return new Date(value).toLocaleString();
  }
}

function compareNullable(a: number | null, b: number | null) {
  return (a ?? -Infinity) - (b ?? -Infinity);
}

export function OutboundReport({ query, canExportCsv }: { query: ReportQuery | null; canExportCsv: boolean }) {
  const queryKey = query ? JSON.stringify(query) : null;
  const [result, setResult] = useState<{ key: string; data: OutboundReportData | null; error: string | null } | null>(
    null
  );
  const [exporting, setExporting] = useState(false);

  useEffect(() => {
    if (!query || !queryKey) return;
    let cancelled = false;
    reportService
      .getOutbound(query)
      .then((data) => {
        if (!cancelled) setResult({ key: queryKey, data, error: null });
      })
      .catch((err) => {
        console.error("Failed to load outbound report", err);
        if (!cancelled) {
          setResult((previous) => ({
            key: queryKey,
            data: previous?.data ?? null,
            error: "Could not load the outbound report. Try again in a moment.",
          }));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [query, queryKey]);

  const data = result?.data ?? null;
  const isLoading = queryKey !== null && result?.key !== queryKey;
  const error = result?.key === queryKey ? result.error : null;

  const handleExport = async () => {
    if (!query) return;
    setExporting(true);
    try {
      const blob = await reportService.downloadCsv("outbound", query);
      downloadBlob(blob, `report-outbound-${query.from}-to-${query.to}.csv`);
    } catch (err) {
      console.error("Failed to export outbound report", err);
      toast.error("Failed to export CSV");
    } finally {
      setExporting(false);
    }
  };

  if (!query) {
    return <Empty description="Pick a date range to see reports." />;
  }

  if (!data) {
    return (
      <>
        {error && <Alert type="error" showIcon title={error} className="mb-4" />}
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          {Array.from({ length: 3 }, (_, i) => (
            <Card key={i}>
              <Skeleton active paragraph={{ rows: 2 }} />
            </Card>
          ))}
        </div>
      </>
    );
  }

  const { summary } = data;
  const channelRows: ChannelRow[] = Object.entries(data.byChannel)
    .filter(([channel]) => !query.channelType || channel === query.channelType)
    .map(([channel, totals]) => ({ ...totals, channel }));
  const skipReasons = Object.entries(data.skipReasons)
    .map(([reason, value]) => ({ label: SKIP_REASON_LABELS[reason] || reason, value }))
    .sort((a, b) => b.value - a.value);

  const channelColumns: ColumnsType<ChannelRow> = [
    { title: "Channel", dataIndex: "channel", key: "channel", render: (value: string) => CHANNEL_LABELS[value] || value },
    { title: "Campaigns", dataIndex: "campaigns", key: "campaigns", align: "right" },
    { title: "Reached", key: "reached", align: "right", render: (_, row) => formatCount(reached(row)) },
    {
      title: "Replied",
      key: "replied",
      align: "right",
      render: (_, row) => (
        <span>
          {formatCount(row.replied)}
          <span className="ml-1 text-xs text-slate-500">{formatPercent(row.replyRate)}</span>
        </span>
      ),
    },
    { title: "Failed", dataIndex: "failed", key: "failed", align: "right" },
    { title: "Skipped", dataIndex: "skipped", key: "skipped", align: "right" },
  ];

  const campaignColumns: ColumnsType<OutboundReportCampaign> = [
    {
      title: "Campaign",
      key: "name",
      render: (_, row) => (
        <Link href={`/dashboard/outbound?campaignId=${row.id}`} className="font-medium text-white hover:underline">
          {row.name}
        </Link>
      ),
      sorter: (a, b) => a.name.localeCompare(b.name),
    },
    {
      title: "Channel",
      dataIndex: "channel",
      key: "channel",
      render: (value: string) => <Tag className="m-0">{CHANNEL_LABELS[value] || value}</Tag>,
    },
    {
      title: "Status",
      dataIndex: "status",
      key: "status",
      render: (value: string) => (
        <Tag className="m-0" color={STATUS_COLORS[value as CampaignStatus]}>
          {CAMPAIGN_STATUS_LABELS[value] || value}
        </Tag>
      ),
    },
    {
      title: "Started",
      key: "startedAt",
      render: (_, row) => <span className="whitespace-nowrap">{formatStartedAt(row.startedAt, data.timezone)}</span>,
      sorter: (a, b) => (a.startedAt ?? "").localeCompare(b.startedAt ?? ""),
      defaultSortOrder: "descend",
    },
    {
      title: "Reached",
      key: "reached",
      align: "right",
      render: (_, row) => formatCount(reached(row)),
      sorter: (a, b) => reached(a) - reached(b),
    },
    { title: "Failed", dataIndex: "failed", key: "failed", align: "right", sorter: (a, b) => a.failed - b.failed },
    {
      title: "Replied",
      key: "replied",
      align: "right",
      render: (_, row) => (
        <span className="whitespace-nowrap">
          {formatCount(row.replied)}
          <span className="ml-1 text-xs text-slate-500">{formatPercent(row.replyRate)}</span>
        </span>
      ),
      sorter: (a, b) => compareNullable(a.replyRate, b.replyRate),
    },
    {
      title: "Median reply",
      key: "medianReply",
      align: "right",
      render: (_, row) => formatDuration(row.medianReplySeconds),
      sorter: (a, b) => compareNullable(a.medianReplySeconds, b.medianReplySeconds),
    },
    {
      title: "Unsubscribed",
      key: "unsubscribed",
      align: "right",
      render: (_, row) =>
        row.channel === "EMAIL" ? (
          <span className="whitespace-nowrap">
            {formatCount(row.unsubscribed)}
            <span className="ml-1 text-xs text-slate-500">{formatPercent(row.unsubscribeRate)}</span>
          </span>
        ) : (
          <span className="text-slate-500">-</span>
        ),
    },
  ];

  return (
    <>
      {error && <Alert type="error" showIcon title={error} className="mb-4" />}
      <div className={["space-y-4 transition-opacity", isLoading ? "opacity-50" : "opacity-100"].join(" ")}>
        <div className="grid gap-4 md:grid-cols-2 xl:grid-cols-3">
          <KpiCard
            title="Campaigns"
            value={summary.campaigns}
            detail={<span className="text-slate-500">{formatCount(summary.recipients)} recipients</span>}
          />
          <KpiCard
            title="Recipients reached"
            value={reached(summary)}
            detail={
              <span className="text-slate-500">
                {summary.dispatched > 0
                  ? `${formatCount(summary.dispatched)} email awaiting confirmation`
                  : `${formatCount(summary.sent)} confirmed sent`}
              </span>
            }
          />
          <KpiCard
            title="Reply rate"
            value={formatPercent(summary.replyRate)}
            detail={<span className="text-slate-500">{formatCount(summary.replied)} recipients replied</span>}
          />
          <KpiCard
            title="Median time to reply"
            value={formatDuration(summary.medianReplySeconds)}
            detail={<span className="text-slate-500">From send to the first customer reply</span>}
          />
          <KpiCard
            title="Unsubscribe rate"
            value={formatPercent(summary.unsubscribeRate)}
            detail={
              <span className="text-slate-500">
                {formatCount(summary.unsubscribed)} unsubscribed from email campaigns
              </span>
            }
          />
          <KpiCard
            title="Not delivered"
            value={summary.failed}
            detail={
              <span className="text-slate-500">
                failed · {formatCount(summary.skipped)} skipped · {formatCount(summary.pending)} not sent
              </span>
            }
          />
        </div>

        <div className="grid gap-4 xl:grid-cols-2">
          <ReportCard title="By channel" description="Campaigns started in this period, grouped by channel.">
            <Table
              size="middle"
              rowKey="channel"
              columns={channelColumns}
              dataSource={channelRows}
              pagination={false}
            />
          </ReportCard>

          <ReportCard title="Why recipients were skipped" description="Contacts in the segment that could not be messaged.">
            {skipReasons.length > 0 ? (
              <RankedBarChart rows={skipReasons} />
            ) : (
              <Empty image={Empty.PRESENTED_IMAGE_SIMPLE} description="No skipped recipients in this period" />
            )}
          </ReportCard>
        </div>

        <ReportCard
          title="Campaigns"
          description="Campaigns that started sending in this period. Replies are counted whenever they arrive."
          extra={
            canExportCsv ? (
              <Button size="small" icon={<Download size={14} />} loading={exporting} onClick={handleExport}>
                Export CSV
              </Button>
            ) : null
          }
        >
          <Table
            size="middle"
            rowKey="id"
            columns={campaignColumns}
            dataSource={data.campaigns}
            scroll={{ x: "max-content" }}
            pagination={data.campaigns.length > 20 ? { pageSize: 20, size: "small" } : false}
            locale={{ emptyText: "No campaigns started in this period" }}
          />
          {data.truncated && (
            <div className="mt-3 text-xs text-slate-500">
              Showing the {formatCount(data.campaigns.length)} most recent campaigns. Totals above include every
              campaign in the period.
            </div>
          )}
        </ReportCard>
      </div>
    </>
  );
}
