"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Button, Empty, Select, Table, Tag } from "antd";
import { BarChartOutlined, PlusOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import { useReportAccess } from "@/features/dashboard/reports/use-report-access";
import {
  outboundService,
  type Campaign,
  type CampaignChannel,
  type CampaignStatus,
  type PageResult,
} from "@/services/outbound.service";
import { CampaignEditorDrawer } from "./components/campaign-editor-drawer";
import { CampaignDetailDrawer } from "./components/campaign-detail-drawer";
import { CHANNEL_LABELS, STATUS_COLORS, STATUS_LABELS, formatDateTime } from "./outbound-labels";
import { useOutboundLookups } from "./use-outbound-lookups";

const PAGE_SIZE = 20;
const POLL_MS = 8000;
const STATUSES: CampaignStatus[] = ["DRAFT", "SCHEDULED", "PAUSED", "SENDING", "SENT", "CANCELLED", "FAILED"];
const CHANNELS: CampaignChannel[] = ["EMAIL", "TELEGRAM"];

interface LoadedPage {
  key: string;
  result: PageResult<Campaign> | null;
}

function isRunning(campaign: Campaign) {
  return campaign.status === "SCHEDULED" || campaign.status === "PAUSED" || campaign.status === "SENDING";
}

export function OutboundPage() {
  const tenantId = useActiveWorkspace();
  const timezone = useWorkspaceTimezone();
  const { can } = usePermissions();
  const canManage = can(PERMISSIONS.outbound.bulkMessage);
  const canSendEmail = can(PERMISSIONS.outbound.sendEmails);
  const canExport = can(PERMISSIONS.outbound.exportData);
  const { canViewReports } = useReportAccess();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [loaded, setLoaded] = useState<LoadedPage>({ key: "", result: null });
  const [status, setStatus] = useState<CampaignStatus | undefined>();
  const [channel, setChannel] = useState<CampaignChannel | undefined>();
  const [page, setPage] = useState(0);
  const [editor, setEditor] = useState<{ open: boolean; campaign: Campaign | null }>({ open: false, campaign: null });
  const urlCampaignId = searchParams.get("campaignId");
  const [seenUrlCampaignId, setSeenUrlCampaignId] = useState(urlCampaignId);
  const [detailId, setDetailId] = useState<string | null>(urlCampaignId);
  const [reloadKey, setReloadKey] = useState(0);

  if (urlCampaignId !== seenUrlCampaignId) {
    setSeenUrlCampaignId(urlCampaignId);
    if (urlCampaignId) setDetailId(urlCampaignId);
  }

  const requestKey = `${tenantId}|${status ?? ""}|${channel ?? ""}|${page}|${reloadKey}`;
  const data = loaded.result;
  const loading = loaded.key !== requestKey;

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    outboundService
      .list({ status, channel, page, size: PAGE_SIZE })
      .then((result) => {
        if (!cancelled) setLoaded({ key: requestKey, result });
      })
      .catch((err) => {
        console.error("Failed to load campaigns", err);
        if (cancelled) return;
        toast.error("Failed to load campaigns");
        setLoaded((prev) => ({ key: requestKey, result: prev.result }));
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, status, channel, page, requestKey]);

  const hasRunning = !loading && !!data?.items.some(isRunning);

  useEffect(() => {
    if (!tenantId || !hasRunning) return;
    let cancelled = false;
    const timer = setTimeout(() => {
      if (document.hidden) {
        setLoaded((prev) => ({ ...prev }));
        return;
      }
      outboundService
        .list({ status, channel, page, size: PAGE_SIZE })
        .then((result) => {
          if (!cancelled) setLoaded({ key: requestKey, result });
        })
        .catch((err) => {
          console.error("Failed to refresh campaigns", err);
          if (!cancelled) setLoaded((prev) => ({ ...prev }));
        });
    }, POLL_MS);
    return () => {
      cancelled = true;
      clearTimeout(timer);
    };
  }, [tenantId, hasRunning, status, channel, page, requestKey, loaded]);

  const creatorIds = useMemo(
    () => (data?.items ?? []).map((item) => item.createdBy ?? "").filter(Boolean),
    [data]
  );
  const lookups = useOutboundLookups(tenantId, creatorIds);

  const reload = useCallback(() => setReloadKey((key) => key + 1), []);

  const closeDetail = () => {
    setDetailId(null);
    if (searchParams.has("campaignId")) {
      const params = new URLSearchParams(searchParams.toString());
      params.delete("campaignId");
      const search = params.toString();
      router.replace(search ? `${pathname}?${search}` : pathname, { scroll: false });
    }
  };

  const handleSaved = (saved: Campaign) => {
    setEditor({ open: false, campaign: null });
    reload();
    setDetailId(saved.id);
  };

  const renderCounts = (campaign: Campaign) => {
    const counts = campaign.recipientCounts ?? {};
    if (campaign.status === "DRAFT" || campaign.status === "SCHEDULED") {
      return <span className="text-slate-500">—</span>;
    }
    return (
      <span className="text-xs text-slate-300">
        {(counts.SENT ?? 0) + (counts.DISPATCHED ?? 0)} sent · {counts.FAILED ?? 0} failed · {counts.SKIPPED ?? 0} skipped ·{" "}
        {campaign.repliedCount} replied
      </span>
    );
  };

  return (
    <CrmAntdProvider>
      <div className="h-full overflow-auto p-6 lg:p-8">
        <div className="mx-auto max-w-6xl space-y-6">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h1 className="text-2xl font-semibold text-white">Outbound</h1>
              <p className="mt-1 text-sm text-slate-400">
                Send proactive messages to a segment via Email or Telegram. Customer replies go directly to Inbox.
              </p>
            </div>
            <div className="flex items-center gap-2">
              {canViewReports && (
                <Link href="/dashboard/reports?tab=outbound">
                  <Button icon={<BarChartOutlined />}>View reports</Button>
                </Link>
              )}
              {canManage && (
                <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditor({ open: true, campaign: null })}>
                  Create campaign
                </Button>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2 border-b border-white/10 pb-2 text-sm">
            <span className="rounded-lg bg-white/10 px-3 py-1.5 font-medium text-white">Campaigns</span>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Select
              allowClear
              placeholder="All statuses"
              className="w-48"
              value={status}
              onChange={(value) => {
                setStatus(value);
                setPage(0);
              }}
              options={STATUSES.map((value) => ({ value, label: STATUS_LABELS[value] }))}
            />
            <Select
              allowClear
              placeholder="All channels"
              className="w-40"
              value={channel}
              onChange={(value) => {
                setChannel(value);
                setPage(0);
              }}
              options={CHANNELS.map((value) => ({ value, label: CHANNEL_LABELS[value] }))}
            />
          </div>

          <Table<Campaign>
            rowKey="id"
            loading={loading}
            dataSource={data?.items ?? []}
            onRow={(record) => ({ onClick: () => setDetailId(record.id), className: "cursor-pointer" })}
            locale={{
              emptyText: (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={status || channel ? "No campaigns match these filters" : "No campaigns yet"}
                />
              ),
            }}
            pagination={{
              current: (data?.page ?? 0) + 1,
              pageSize: PAGE_SIZE,
              total: data?.totalItems ?? 0,
              showSizeChanger: false,
              onChange: (next) => setPage(next - 1),
            }}
            columns={[
              { title: "Name", dataIndex: "name", render: (value: string) => <span className="font-medium">{value}</span> },
              {
                title: "Channel",
                render: (_, campaign) => (
                  <div className="flex flex-col gap-0.5">
                    <Tag className="m-0 w-fit">{CHANNEL_LABELS[campaign.channel]}</Tag>
                    <span className="text-xs text-slate-400">{lookups.senderName(campaign.channelId)}</span>
                  </div>
                ),
              },
              { title: "Audience", render: (_, campaign) => lookups.segmentName(campaign.segmentId) },
              {
                title: "Status",
                dataIndex: "status",
                render: (value: CampaignStatus) => <Tag color={STATUS_COLORS[value]}>{STATUS_LABELS[value]}</Tag>,
              },
              {
                title: "Time",
                render: (_, campaign) =>
                  campaign.status === "SCHEDULED"
                    ? `Scheduled ${formatDateTime(campaign.scheduledAt, timezone)}`
                    : formatDateTime(campaign.startedAt ?? campaign.updatedAt, timezone),
              },
              { title: "Results", render: (_, campaign) => renderCounts(campaign) },
            ]}
          />
        </div>

        {editor.open && (
          <CampaignEditorDrawer
            open={editor.open}
            tenantId={tenantId}
            campaign={editor.campaign}
            canSendEmail={canSendEmail}
            onClose={() => setEditor({ open: false, campaign: null })}
            onSaved={handleSaved}
          />
        )}

        <CampaignDetailDrawer
          campaignId={detailId}
          lookups={lookups}
          canManage={canManage}
          canSendEmail={canSendEmail}
          canExport={canExport}
          onClose={closeDetail}
          onEdit={(campaign) => {
            closeDetail();
            setEditor({ open: true, campaign });
          }}
          onChanged={() => reload()}
          onDuplicated={(copy) => {
            reload();
            setDetailId(copy.id);
          }}
        />
      </div>
    </CrmAntdProvider>
  );
}
