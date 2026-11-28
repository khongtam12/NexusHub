"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import DOMPurify from "dompurify";
import dayjs, { type Dayjs } from "dayjs";
import { Alert, Button, DatePicker, Drawer, Input, Modal, Popconfirm, Radio, Select, Table, Tag } from "antd";
import { DownloadOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { downloadBlob } from "@/lib/download";
import { getActiveTenantTimezone, getBrowserTimezone } from "@/utils/timezone";
import { ApiError } from "@/services/api";
import { useAuthStore } from "@/stores/auth-store";
import {
  outboundService,
  type Campaign,
  type CampaignRecipient,
  type PageResult,
  type RecipientStatus,
} from "@/services/outbound.service";
import {
  CHANNEL_LABELS,
  FAILURE_REASON_LABELS,
  RECIPIENT_STATUS_COLORS,
  RECIPIENT_STATUS_LABELS,
  SKIP_REASON_LABELS,
  STATUS_COLORS,
  STATUS_LABELS,
  formatDateTime,
} from "../outbound-labels";
import type { OutboundLookups } from "../use-outbound-lookups";

const POLL_MS = 8000;
const RECIPIENT_STATUSES: RecipientStatus[] = ["PENDING", "DISPATCHED", "SENT", "FAILED", "SKIPPED"];

interface CampaignDetailDrawerProps {
  campaignId: string | null;
  lookups: OutboundLookups;
  canManage: boolean;
  canExport: boolean;
  onClose: () => void;
  onEdit: (campaign: Campaign) => void;
  onChanged: (campaign: Campaign | null, removedId?: string) => void;
  onDuplicated: (campaign: Campaign) => void;
}

export function CampaignDetailDrawer({
  campaignId,
  lookups,
  canManage,
  canExport,
  onClose,
  onEdit,
  onChanged,
  onDuplicated,
}: CampaignDetailDrawerProps) {
  const userEmail = useAuthStore((state) => state.user?.email ?? "");
  const [campaign, setCampaign] = useState<Campaign | null>(null);
  const [recipients, setRecipients] = useState<PageResult<CampaignRecipient> | null>(null);
  const [statusFilter, setStatusFilter] = useState<RecipientStatus | undefined>();
  const [page, setPage] = useState(0);
  const [sendOpen, setSendOpen] = useState(false);
  const [testOpen, setTestOpen] = useState(false);
  const [exporting, setExporting] = useState(false);
  const [duplicating, setDuplicating] = useState(false);

  const load = useCallback(async (id: string, filter: RecipientStatus | undefined, pageIndex: number) => {
    try {
      const [detail, list] = await Promise.all([
        outboundService.get(id),
        outboundService.recipients(id, { status: filter, page: pageIndex, size: 50 }),
      ]);
      setCampaign(detail);
      setRecipients(list);
      return detail;
    } catch (err) {
      console.error("Failed to load campaign", err);
      toast.error("Không tải được chiến dịch");
      return null;
    }
  }, []);

  useEffect(() => {
    if (!campaignId) return;
    let cancelled = false;
    let timer: ReturnType<typeof setTimeout> | undefined;
    const tick = async () => {
      const detail = await load(campaignId, statusFilter, page);
      if (cancelled || !detail) return;
      if (detail.status === "SENDING" || detail.status === "SCHEDULED") {
        timer = setTimeout(tick, POLL_MS);
      }
    };
    tick();
    return () => {
      cancelled = true;
      if (timer) clearTimeout(timer);
    };
  }, [campaignId, statusFilter, page, load]);

  const handleClose = () => {
    setCampaign(null);
    setRecipients(null);
    setStatusFilter(undefined);
    setPage(0);
    onClose();
  };

  const run = async (action: () => Promise<Campaign | void>, success: string) => {
    try {
      const result = await action();
      toast.success(success);
      if (result) {
        setCampaign(result);
        onChanged(result);
      }
      return true;
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Thao tác không thành công");
      }
      return false;
    }
  };

  const handleDelete = async () => {
    if (!campaign) return;
    const ok = await run(() => outboundService.remove(campaign.id), "Đã xoá chiến dịch");
    if (ok) {
      onChanged(null, campaign.id);
      handleClose();
    }
  };

  const handleDuplicate = async () => {
    if (!campaign) return;
    setDuplicating(true);
    try {
      const copy = await outboundService.duplicate(campaign.id);
      toast.success(`Đã tạo nháp "${copy.name}"`);
      setRecipients(null);
      setStatusFilter(undefined);
      setPage(0);
      onDuplicated(copy);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Không nhân bản được chiến dịch");
      }
    } finally {
      setDuplicating(false);
    }
  };

  const handleExport = async () => {
    if (!campaign) return;
    setExporting(true);
    try {
      const blob = await outboundService.downloadRecipientsCsv(campaign.id, getActiveTenantTimezone());
      downloadBlob(blob, `campaign-${campaign.id}-recipients.csv`);
    } catch (err) {
      console.error("Failed to export recipients", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Không xuất được danh sách người nhận");
      }
    } finally {
      setExporting(false);
    }
  };

  const counts = campaign?.recipientCounts ?? {};
  const isDraft = campaign?.status === "DRAFT";
  const cancellable = campaign?.status === "SCHEDULED" || campaign?.status === "SENDING";
  const isScheduled = campaign?.status === "SCHEDULED";

  return (
    <Drawer
      open={!!campaignId}
      onClose={handleClose}
      width={860}
      title={campaign?.name ?? "Chiến dịch"}
      extra={
        campaign &&
        canManage && (
          <div className="flex gap-2">
            {isDraft && <Button onClick={() => onEdit(campaign)}>Sửa</Button>}
            {isDraft && campaign.channel === "EMAIL" && <Button onClick={() => setTestOpen(true)}>Gửi thử</Button>}
            {isDraft && (
              <Button type="primary" onClick={() => setSendOpen(true)}>
                Gửi
              </Button>
            )}
            {isDraft && (
              <Popconfirm title="Xoá chiến dịch nháp này?" okText="Xoá" cancelText="Huỷ" onConfirm={handleDelete}>
                <Button danger>Xoá</Button>
              </Popconfirm>
            )}
            <Button loading={duplicating} onClick={handleDuplicate}>
              Nhân bản
            </Button>
            {isScheduled && (
              <Popconfirm
                title="Đưa chiến dịch về nháp? Lịch gửi sẽ bị bỏ, bạn có thể sửa rồi lên lịch lại."
                okText="Về nháp"
                cancelText="Đóng"
                onConfirm={() => run(() => outboundService.unschedule(campaign.id), "Đã đưa chiến dịch về nháp")}
              >
                <Button>Về nháp</Button>
              </Popconfirm>
            )}
            {cancellable && (
              <Popconfirm
                title="Huỷ chiến dịch? Người nhận chưa được gửi sẽ không nhận tin."
                okText="Huỷ chiến dịch"
                cancelText="Đóng"
                onConfirm={() => run(() => outboundService.cancel(campaign.id), "Đã huỷ chiến dịch")}
              >
                <Button danger>Huỷ gửi</Button>
              </Popconfirm>
            )}
          </div>
        )
      }
    >
      {campaign && (
        <div className="space-y-5 text-sm">
          <div className="flex flex-wrap items-center gap-2">
            <Tag color={STATUS_COLORS[campaign.status]}>{STATUS_LABELS[campaign.status]}</Tag>
            <Tag>{CHANNEL_LABELS[campaign.channel]}</Tag>
            <span className="text-slate-400">
              {campaign.status === "SCHEDULED"
                ? `Hẹn gửi: ${formatDateTime(campaign.scheduledAt)}`
                : campaign.startedAt
                  ? `Bắt đầu: ${formatDateTime(campaign.startedAt)}`
                  : `Tạo lúc: ${formatDateTime(campaign.createdAt)}`}
            </span>
          </div>

          <div className="grid grid-cols-1 gap-x-6 gap-y-2 rounded-lg border border-white/10 bg-white/5 p-3 sm:grid-cols-2">
            <Info label="Đối tượng" value={lookups.segmentName(campaign.segmentId)} />
            <Info
              label={campaign.channel === "EMAIL" ? "Gửi từ" : "Gửi qua bot"}
              value={lookups.senderName(campaign.channelId)}
            />
            <Info label="Reply vào" value={campaign.replyInboxName || "—"} />
            <Info label="Người tạo" value={lookups.creatorName(campaign.createdBy)} />
          </div>

          {campaign.status === "FAILED" && campaign.failureReason && (
            <Alert type="error" showIcon message="Chiến dịch dừng do lỗi" description={campaign.failureReason} />
          )}

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-6">
            <Stat label="Chờ gửi" value={counts.PENDING ?? 0} />
            <Stat label="Đã đẩy đi" value={counts.DISPATCHED ?? 0} />
            <Stat label="Đã gửi" value={counts.SENT ?? 0} />
            <Stat label="Lỗi" value={counts.FAILED ?? 0} />
            <Stat label="Bỏ qua" value={counts.SKIPPED ?? 0} />
            <Stat label="Đã trả lời" value={campaign.repliedCount} />
          </div>

          {campaign.channel === "EMAIL" && (
            <div className="rounded-lg border border-white/10 bg-white/5 p-3">
              <div className="mb-1 text-xs text-slate-400">Tiêu đề</div>
              <div className="font-medium text-white">{campaign.subject}</div>
            </div>
          )}
          <div className="rounded-lg border border-white/10 bg-white/5 p-3">
            <div className="mb-1 text-xs text-slate-400">Nội dung</div>
            {campaign.channel === "EMAIL" ? (
              <div className="prose prose-invert max-w-none text-sm" dangerouslySetInnerHTML={{ __html: DOMPurify.sanitize(campaign.body, { USE_PROFILES: { html: true } }) }} />
            ) : (
              <div className="whitespace-pre-wrap">{campaign.body}</div>
            )}
          </div>

          <div>
            <div className="mb-2 flex items-center justify-between">
              <div className="font-medium text-white">Người nhận</div>
              <div className="flex items-center gap-2">
                {canExport && !isDraft && (
                  <Button icon={<DownloadOutlined />} loading={exporting} onClick={handleExport}>
                    Xuất CSV
                  </Button>
                )}
                <Select
                  allowClear
                  placeholder="Mọi trạng thái"
                  className="w-44"
                  value={statusFilter}
                  onChange={(value) => {
                    setStatusFilter(value);
                    setPage(0);
                  }}
                  options={RECIPIENT_STATUSES.map((status) => ({ value: status, label: RECIPIENT_STATUS_LABELS[status] }))}
                />
              </div>
            </div>
            <Table<CampaignRecipient>
              rowKey="id"
              size="small"
              dataSource={recipients?.items ?? []}
              locale={{
                emptyText: isDraft ? "Danh sách người nhận được chốt khi chiến dịch bắt đầu gửi" : "Chưa có người nhận",
              }}
              pagination={{
                current: (recipients?.page ?? 0) + 1,
                pageSize: 50,
                total: recipients?.totalItems ?? 0,
                showSizeChanger: false,
                onChange: (next) => setPage(next - 1),
              }}
              columns={[
                { title: "Contact", dataIndex: "contactName", render: (value: string | null) => value || "—" },
                { title: "Địa chỉ", dataIndex: "address", render: (value: string | null) => value || "—" },
                {
                  title: "Trạng thái",
                  render: (_, row) => (
                    <div className="flex flex-col gap-0.5">
                      <Tag className="m-0 w-fit" color={RECIPIENT_STATUS_COLORS[row.status]}>
                        {RECIPIENT_STATUS_LABELS[row.status]}
                      </Tag>
                      {row.skipReason && <span className="text-xs text-slate-400">{SKIP_REASON_LABELS[row.skipReason]}</span>}
                      {row.failureReason && (
                        <span className="text-xs text-red-400">{FAILURE_REASON_LABELS[row.failureReason]}</span>
                      )}
                    </div>
                  ),
                },
                { title: "Gửi lúc", render: (_, row) => formatDateTime(row.sentAt ?? row.dispatchedAt) },
                {
                  title: "Trả lời",
                  render: (_, row) => (row.repliedAt ? formatDateTime(row.repliedAt) : "—"),
                },
                {
                  title: "",
                  render: (_, row) =>
                    row.conversationId ? (
                      <Link
                        href={`/dashboard/inbox?conversationId=${encodeURIComponent(row.conversationId)}`}
                        className="text-sky-400 hover:text-sky-300"
                      >
                        Mở hội thoại
                      </Link>
                    ) : null,
                },
              ]}
            />
          </div>
        </div>
      )}

      {campaign && (
        <SendModal
          open={sendOpen}
          campaign={campaign}
          onClose={() => setSendOpen(false)}
          onSend={async (scheduledAt) => {
            const ok = await run(
              () => outboundService.schedule(campaign.id, scheduledAt),
              scheduledAt ? "Đã lên lịch gửi" : "Chiến dịch sẽ bắt đầu gửi trong giây lát"
            );
            if (ok) setSendOpen(false);
          }}
        />
      )}

      {campaign && (
        <TestModal
          open={testOpen}
          defaultEmail={userEmail}
          onClose={() => setTestOpen(false)}
          onSend={async (email) => {
            const ok = await run(() => outboundService.sendTest(campaign.id, email), `Đã gửi thử tới ${email}`);
            if (ok) setTestOpen(false);
          }}
        />
      )}
    </Drawer>
  );
}

function Stat({ label, value }: { label: string; value: number }) {
  return (
    <div className="rounded-lg border border-white/10 bg-white/5 px-3 py-2">
      <div className="text-xs text-slate-400">{label}</div>
      <div className="text-lg font-semibold text-white">{value}</div>
    </div>
  );
}

function Info({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex min-w-0 gap-2">
      <span className="shrink-0 text-slate-400">{label}:</span>
      <span className="truncate text-white" title={value}>
        {value}
      </span>
    </div>
  );
}

function SendModal({
  open,
  campaign,
  onClose,
  onSend,
}: {
  open: boolean;
  campaign: Campaign;
  onClose: () => void;
  onSend: (scheduledAt: string | null) => Promise<void>;
}) {
  const [mode, setMode] = useState<"now" | "later">("now");
  const [at, setAt] = useState<Dayjs | null>(null);
  const [eligible, setEligible] = useState<number | null>(null);
  const [sending, setSending] = useState(false);

  useEffect(() => {
    if (!open) return;
    let cancelled = false;
    outboundService
      .previewAudience({ channel: campaign.channel, channelId: campaign.channelId, segmentId: campaign.segmentId })
      .then((result) => {
        if (!cancelled) setEligible(result.eligible);
      })
      .catch(() => {
        if (!cancelled) setEligible(null);
      });
    return () => {
      cancelled = true;
    };
  }, [open, campaign.channel, campaign.channelId, campaign.segmentId]);

  const disabled = mode === "later" && (!at || at.isBefore(dayjs()));
  const workspaceZone = getActiveTenantTimezone();
  const zoneDiffers = at !== null && formatDateTime(at.toISOString(), workspaceZone) !== formatDateTime(at.toISOString(), getBrowserTimezone());

  return (
    <Modal
      open={open}
      title="Gửi chiến dịch"
      onCancel={onClose}
      okText={mode === "now" ? "Gửi ngay" : "Lên lịch"}
      cancelText="Huỷ"
      confirmLoading={sending}
      okButtonProps={{ disabled }}
      onOk={async () => {
        setSending(true);
        await onSend(mode === "later" && at ? at.toISOString() : null);
        setSending(false);
      }}
    >
      <div className="space-y-4 text-sm">
        <div>
          Gửi qua <b>{CHANNEL_LABELS[campaign.channel]}</b> tới{" "}
          <b>{eligible === null ? "..." : eligible}</b> người nhận hợp lệ (tính tại thời điểm hiện tại; danh sách
          được chốt khi bắt đầu gửi).
        </div>
        <Radio.Group value={mode} onChange={(e) => setMode(e.target.value)}>
          <Radio value="now">Gửi ngay</Radio>
          <Radio value="later">Hẹn giờ</Radio>
        </Radio.Group>
        {mode === "later" && (
          <DatePicker
            showTime
            className="w-full"
            value={at}
            onChange={setAt}
            disabledDate={(date) => date.isBefore(dayjs().startOf("day"))}
            format="DD/MM/YYYY HH:mm"
          />
        )}
        {mode === "later" && at && zoneDiffers && (
          <div className="text-xs text-slate-400">
            Giờ trên là giờ máy bạn, tương ứng {formatDateTime(at.toISOString(), workspaceZone)} giờ workspace ({workspaceZone}).
          </div>
        )}
      </div>
    </Modal>
  );
}

function TestModal({
  open,
  defaultEmail,
  onClose,
  onSend,
}: {
  open: boolean;
  defaultEmail: string;
  onClose: () => void;
  onSend: (email: string) => Promise<void>;
}) {
  const [email, setEmail] = useState(defaultEmail);
  const [sending, setSending] = useState(false);

  return (
    <Modal
      open={open}
      title="Gửi thử email"
      onCancel={onClose}
      okText="Gửi thử"
      cancelText="Huỷ"
      confirmLoading={sending}
      okButtonProps={{ disabled: !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim()) }}
      onOk={async () => {
        setSending(true);
        await onSend(email.trim());
        setSending(false);
      }}
    >
      <div className="space-y-2 text-sm">
        <div className="text-slate-400">Email thử dùng dữ liệu mẫu cho các biến và không tạo hội thoại.</div>
        <Input value={email} onChange={(e) => setEmail(e.target.value)} placeholder="email@cua-ban.com" />
      </div>
    </Modal>
  );
}
