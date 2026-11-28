"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Button, Empty, Select, Table, Tag } from "antd";
import { BarChartOutlined, PlusOutlined } from "@ant-design/icons";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { toast } from "@/components/ui/toast";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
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
const STATUSES: CampaignStatus[] = ["DRAFT", "SCHEDULED", "SENDING", "SENT", "CANCELLED", "FAILED"];
const CHANNELS: CampaignChannel[] = ["EMAIL", "TELEGRAM"];

interface LoadedPage {
  key: string;
  result: PageResult<Campaign> | null;
}

function isRunning(campaign: Campaign) {
  return campaign.status === "SCHEDULED" || campaign.status === "SENDING";
}

export function OutboundPage() {
  const tenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManage = can(PERMISSIONS.outbound.bulkMessage);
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
        toast.error("Không tải được danh sách chiến dịch");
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
        {(counts.SENT ?? 0) + (counts.DISPATCHED ?? 0)} đã gửi · {counts.FAILED ?? 0} lỗi · {counts.SKIPPED ?? 0} bỏ qua ·{" "}
        {campaign.repliedCount} trả lời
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
                Gửi tin chủ động tới một segment qua Email hoặc Telegram. Khách trả lời sẽ vào Inbox.
              </p>
            </div>
            <div className="flex items-center gap-2">
              {canViewReports && (
                <Link href="/dashboard/reports?tab=outbound">
                  <Button icon={<BarChartOutlined />}>Xem báo cáo</Button>
                </Link>
              )}
              {canManage && (
                <Button type="primary" icon={<PlusOutlined />} onClick={() => setEditor({ open: true, campaign: null })}>
                  Tạo chiến dịch
                </Button>
              )}
            </div>
          </div>

          <div className="flex flex-wrap items-center gap-2">
            <Select
              allowClear
              placeholder="Mọi trạng thái"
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
              placeholder="Mọi kênh"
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
                  description={status || channel ? "Không có chiến dịch khớp bộ lọc" : "Chưa có chiến dịch nào"}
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
              { title: "Tên", dataIndex: "name", render: (value: string) => <span className="font-medium">{value}</span> },
              {
                title: "Kênh",
                render: (_, campaign) => (
                  <div className="flex flex-col gap-0.5">
                    <Tag className="m-0 w-fit">{CHANNEL_LABELS[campaign.channel]}</Tag>
                    <span className="text-xs text-slate-400">{lookups.senderName(campaign.channelId)}</span>
                  </div>
                ),
              },
              { title: "Đối tượng", render: (_, campaign) => lookups.segmentName(campaign.segmentId) },
              {
                title: "Trạng thái",
                dataIndex: "status",
                render: (value: CampaignStatus) => <Tag color={STATUS_COLORS[value]}>{STATUS_LABELS[value]}</Tag>,
              },
              {
                title: "Thời gian",
                render: (_, campaign) =>
                  campaign.status === "SCHEDULED"
                    ? `Hẹn ${formatDateTime(campaign.scheduledAt)}`
                    : formatDateTime(campaign.startedAt ?? campaign.updatedAt),
              },
              { title: "Kết quả", render: (_, campaign) => renderCounts(campaign) },
            ]}
          />
        </div>

        {editor.open && (
          <CampaignEditorDrawer
            open={editor.open}
            tenantId={tenantId}
            campaign={editor.campaign}
            onClose={() => setEditor({ open: false, campaign: null })}
            onSaved={handleSaved}
          />
        )}

        <CampaignDetailDrawer
          campaignId={detailId}
          lookups={lookups}
          canManage={canManage}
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
