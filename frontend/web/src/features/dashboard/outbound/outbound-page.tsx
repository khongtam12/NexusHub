"use client";

import { useCallback, useEffect, useState } from "react";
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
import { outboundService, type Campaign, type CampaignStatus, type PageResult } from "@/services/outbound.service";
import { CampaignEditorDrawer } from "./components/campaign-editor-drawer";
import { CampaignDetailDrawer } from "./components/campaign-detail-drawer";
import { CHANNEL_LABELS, STATUS_COLORS, STATUS_LABELS, formatDateTime } from "./outbound-labels";

const PAGE_SIZE = 20;
const STATUSES: CampaignStatus[] = ["DRAFT", "SCHEDULED", "SENDING", "SENT", "CANCELLED", "FAILED"];

export function OutboundPage() {
  const tenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const canManage = can(PERMISSIONS.outbound.bulkMessage);
  const canSendEmail = can(PERMISSIONS.outbound.sendEmails);
  const canExport = can(PERMISSIONS.outbound.exportData);
  const { canViewReports } = useReportAccess();
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [data, setData] = useState<PageResult<Campaign> | null>(null);
  const [loading, setLoading] = useState(true);
  const [status, setStatus] = useState<CampaignStatus | undefined>();
  const [page, setPage] = useState(0);
  const [editor, setEditor] = useState<{ open: boolean; campaign: Campaign | null }>({ open: false, campaign: null });
  const [detailId, setDetailId] = useState<string | null>(() => searchParams.get("campaignId"));
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    if (!tenantId) return;
    let cancelled = false;
    outboundService
      .list({ status, page, size: PAGE_SIZE })
      .then((result) => {
        if (!cancelled) setData(result);
      })
      .catch((err) => {
        console.error("Failed to load campaigns", err);
        if (!cancelled) toast.error("Failed to load campaigns");
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, status, page, reloadKey]);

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

          <div className="flex items-center justify-between">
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
                  description={status ? "No campaigns with this status" : "No campaigns yet"}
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
              { title: "Channel", dataIndex: "channel", render: (value: Campaign["channel"]) => <Tag>{CHANNEL_LABELS[value]}</Tag> },
              {
                title: "Status",
                dataIndex: "status",
                render: (value: CampaignStatus) => <Tag color={STATUS_COLORS[value]}>{STATUS_LABELS[value]}</Tag>,
              },
              {
                title: "Time",
                render: (_, campaign) =>
                  campaign.status === "SCHEDULED"
                    ? `Scheduled ${formatDateTime(campaign.scheduledAt)}`
                    : formatDateTime(campaign.startedAt ?? campaign.updatedAt),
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
          canManage={canManage}
          canSendEmail={canSendEmail}
          canExport={canExport}
          onClose={closeDetail}
          onEdit={(campaign) => {
            closeDetail();
            setEditor({ open: true, campaign });
          }}
          onChanged={() => reload()}
        />
      </div>
    </CrmAntdProvider>
  );
}
