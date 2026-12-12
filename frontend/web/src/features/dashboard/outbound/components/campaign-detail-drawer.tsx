"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import DOMPurify from "dompurify";
import { Alert, Button, Drawer, Input, Modal, Popconfirm, Radio, Select, Table, Tag } from "antd";
import { DownloadOutlined } from "@ant-design/icons";
import { toast } from "@/components/ui/toast";
import { downloadBlob } from "@/lib/download";
import { getBrowserTimezone } from "@/utils/timezone";
import { useWorkspaceSchedulingTimezone, useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { WorkspaceSchedulePicker } from "@/components/ui/workspace-schedule-picker";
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
  canSendEmail: boolean;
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
  canSendEmail,
  canExport,
  onClose,
  onEdit,
  onChanged,
  onDuplicated,
}: CampaignDetailDrawerProps) {
  const timezone = useWorkspaceTimezone();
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
      toast.error("Failed to load campaign");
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
        toast.error(err instanceof ApiError && err.message ? err.message : "Action failed");
      }
      return false;
    }
  };

  const handleDelete = async () => {
    if (!campaign) return;
    const ok = await run(() => outboundService.remove(campaign.id), "Campaign deleted");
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
      toast.success(`Draft "${copy.name}" created`);
      setRecipients(null);
      setStatusFilter(undefined);
      setPage(0);
      onDuplicated(copy);
    } catch (err) {
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error(err instanceof ApiError && err.message ? err.message : "Failed to duplicate campaign");
      }
    } finally {
      setDuplicating(false);
    }
  };

  const handleExport = async () => {
    if (!campaign) return;
    setExporting(true);
    try {
      const blob = await outboundService.downloadRecipientsCsv(campaign.id, timezone);
      downloadBlob(blob, `campaign-${campaign.id}-recipients.csv`);
    } catch (err) {
      console.error("Failed to export recipients", err);
      if (!(err instanceof ApiError && err.status === 403)) {
        toast.error("Failed to export recipient list");
      }
    } finally {
      setExporting(false);
    }
  };

  const counts = campaign?.recipientCounts ?? {};
  const isDraft = campaign?.status === "DRAFT";
  const isPaused = campaign?.status === "PAUSED";
  const isEditable = isDraft || isPaused;
  const cancellable =
    campaign?.status === "SCHEDULED" ||
    campaign?.status === "PAUSED" ||
    campaign?.status === "SENDING";
  const isScheduled = campaign?.status === "SCHEDULED";
  const canMoveToDraft = isScheduled || isPaused;
  const canOperateChannel = canManage && (campaign?.channel !== "EMAIL" || canSendEmail);

  return (
    <Drawer
      open={!!campaignId}
      onClose={handleClose}
      width={860}
      title={campaign?.name ?? "Campaign"}
      extra={
        campaign &&
        canManage && (
          <div className="flex gap-2">
            {isEditable && canOperateChannel && <Button onClick={() => onEdit(campaign)}>Edit</Button>}
            {isEditable && campaign.channel === "EMAIL" && canSendEmail && (
              <Button onClick={() => setTestOpen(true)}>Send test</Button>
            )}
            {isEditable && canOperateChannel && (
              <Button type="primary" onClick={() => setSendOpen(true)}>
                {isPaused ? "Reschedule" : "Send"}
              </Button>
            )}
            {isEditable && (
              <Popconfirm
                title={isPaused ? "Delete this paused campaign?" : "Delete this draft campaign?"}
                okText="Delete"
                cancelText="Cancel"
                onConfirm={handleDelete}
              >
                <Button danger>Delete</Button>
              </Popconfirm>
            )}
            {canOperateChannel && (
              <Button loading={duplicating} onClick={handleDuplicate}>
                Duplicate
              </Button>
            )}
            {canMoveToDraft && canOperateChannel && (
              <Popconfirm
                title="Move campaign back to draft? The schedule will be cleared; you can edit and schedule it again."
                okText="Move to draft"
                cancelText="Close"
                onConfirm={() => run(() => outboundService.unschedule(campaign.id), "Campaign moved back to draft")}
              >
                <Button>Move to draft</Button>
              </Popconfirm>
            )}
            {cancellable && canOperateChannel && (
              <Popconfirm
                title="Cancel campaign? Recipients who haven't been sent to yet will not receive the message."
                okText="Cancel campaign"
                cancelText="Close"
                onConfirm={() => run(() => outboundService.cancel(campaign.id), "Campaign cancelled")}
              >
                <Button danger>Cancel send</Button>
              </Popconfirm>
            )}
          </div>
        )
      }
    >
      {campaign && (
        <div className="space-y-5 text-sm">
          {isPaused && (
            <div className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-4 py-3 text-xs leading-5 text-amber-200">
              <strong className="text-amber-100">Campaign paused automatically:</strong>{" "}
              Sending was paused when your workspace subscription changed or expired. Review the campaign and click{" "}
              <strong className="text-white">Reschedule</strong> to resume sending.
            </div>
          )}
          <div className="flex flex-wrap items-center gap-2">
            <Tag color={STATUS_COLORS[campaign.status]}>{STATUS_LABELS[campaign.status]}</Tag>
            <Tag>{CHANNEL_LABELS[campaign.channel]}</Tag>
            <span className="text-slate-400">
              {campaign.status === "SCHEDULED"
                ? `Scheduled: ${formatDateTime(campaign.scheduledAt, timezone)}`
                : campaign.status === "PAUSED"
                  ? `Paused · Original schedule: ${formatDateTime(campaign.scheduledAt, timezone)}`
                : campaign.startedAt
                  ? `Started: ${formatDateTime(campaign.startedAt, timezone)}`
                  : `Created: ${formatDateTime(campaign.createdAt, timezone)}`}
            </span>
          </div>

          <div className="grid grid-cols-1 gap-x-6 gap-y-2 rounded-lg border border-white/10 bg-white/5 p-3 sm:grid-cols-2">
            <Info label="Audience" value={lookups.segmentName(campaign.segmentId)} />
            <Info
              label={campaign.channel === "EMAIL" ? "Sent from" : "Sent via bot"}
              value={lookups.senderName(campaign.channelId)}
            />
            <Info label="Reply to" value={campaign.replyInboxName || "—"} />
            <Info label="Created by" value={lookups.creatorName(campaign.createdBy)} />
          </div>

          {campaign.status === "FAILED" && campaign.failureReason && (
            <Alert type="error" showIcon message="Campaign stopped due to an error" description={campaign.failureReason} />
          )}

          <div className="grid grid-cols-2 gap-3 sm:grid-cols-6">
            <Stat label="Pending" value={counts.PENDING ?? 0} />
            <Stat label="Dispatched" value={counts.DISPATCHED ?? 0} />
            <Stat label="Sent" value={counts.SENT ?? 0} />
            <Stat label="Failed" value={counts.FAILED ?? 0} />
            <Stat label="Skipped" value={counts.SKIPPED ?? 0} />
            <Stat label="Replied" value={campaign.repliedCount} />
          </div>

          {campaign.channel === "EMAIL" && (
            <div className="rounded-lg border border-white/10 bg-white/5 p-3">
              <div className="mb-1 text-xs text-slate-400">Subject</div>
              <div className="font-medium text-white">{campaign.subject}</div>
            </div>
          )}
          <div className="rounded-lg border border-white/10 bg-white/5 p-3">
            <div className="mb-1 text-xs text-slate-400">Content</div>
            {campaign.channel === "EMAIL" ? (
              <div className="prose prose-invert max-w-none text-sm" dangerouslySetInnerHTML={{ __html: DOMPurify.sanitize(campaign.body, { USE_PROFILES: { html: true } }) }} />
            ) : (
              <div className="whitespace-pre-wrap">{campaign.body}</div>
            )}
          </div>

          <div>
            <div className="mb-2 flex items-center justify-between">
              <div className="font-medium text-white">Recipients</div>
              <div className="flex items-center gap-2">
                {canExport && !isDraft && (
                  <Button icon={<DownloadOutlined />} loading={exporting} onClick={handleExport}>
                    Export CSV
                  </Button>
                )}
                <Select
                  allowClear
                  placeholder="All statuses"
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
                emptyText: isDraft ? "The recipient list is finalized when the campaign starts sending" : "No recipients yet",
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
                { title: "Address", dataIndex: "address", render: (value: string | null) => value || "—" },
                {
                  title: "Status",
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
                { title: "Sent at", render: (_, row) => formatDateTime(row.sentAt ?? row.dispatchedAt, timezone) },
                {
                  title: "Replied",
                  render: (_, row) => (row.repliedAt ? formatDateTime(row.repliedAt, timezone) : "—"),
                },
                {
                  title: "",
                  render: (_, row) =>
                    row.conversationId ? (
                      <Link
                        href={`/dashboard/inbox?conversationId=${encodeURIComponent(row.conversationId)}`}
                        className="text-sky-400 hover:text-sky-300"
                      >
                        Open conversation
                      </Link>
                    ) : null,
                },
              ]}
            />
          </div>
        </div>
      )}

      {campaign && sendOpen && (
        <SendModal
          open={sendOpen}
          campaign={campaign}
          onClose={() => setSendOpen(false)}
          onSend={async (scheduledAt) => {
            const ok = await run(
              () => outboundService.schedule(campaign.id, scheduledAt),
              scheduledAt ? "Campaign scheduled" : "Campaign will start sending shortly"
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
            const ok = await run(() => outboundService.sendTest(campaign.id, email), `Test email sent to ${email}`);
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
  const [at, setAt] = useState<string | null>(null);
  const [schedulePending, setSchedulePending] = useState(false);
  const workspaceZone = useWorkspaceSchedulingTimezone();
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

  const browserZone = getBrowserTimezone();
  const disabled = mode === "later" && (!at || !workspaceZone || schedulePending);

  return (
    <Modal
      open={open}
      title="Send campaign"
      onCancel={onClose}
      okText={mode === "now" ? "Send now" : "Schedule"}
      cancelText="Cancel"
      confirmLoading={sending}
      okButtonProps={{ disabled }}
      onOk={async () => {
        if (mode === "later" && (disabled || !at || Date.parse(at) <= Date.now())) {
          toast.error("Choose a future send time in the workspace time zone.");
          return;
        }
        setSending(true);
        try {
          await onSend(mode === "later" ? at : null);
        } finally {
          setSending(false);
        }
      }}
    >
      <div className="space-y-4 text-sm">
        <div>
          Send via <b>{CHANNEL_LABELS[campaign.channel]}</b> to{" "}
          <b>{eligible === null ? "..." : eligible}</b> eligible recipients (estimated as of now; the final list is
          locked when sending starts).
        </div>
        <Radio.Group value={mode} disabled={sending} onChange={(e) => {
          setMode(e.target.value);
          setAt(null);
          setSchedulePending(false);
        }}>
          <Radio value="now">Send now</Radio>
          <Radio value="later">Schedule for later</Radio>
        </Radio.Group>
        {mode === "later" && (
          <div className="space-y-1.5">
            <label htmlFor="campaign-send-time" className="block text-xs text-slate-300">Send time</label>
            <WorkspaceSchedulePicker
              id="campaign-send-time"
              timeZone={workspaceZone}
              value={at}
              onChange={setAt}
              onPendingChange={setSchedulePending}
              disabled={sending}
            />
          </div>
        )}
        {mode === "later" && at && !schedulePending && workspaceZone !== browserZone && (
          <div className="text-xs text-slate-400">
            Your local time: {formatDateTime(at, browserZone)} ({browserZone}).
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
      title="Send test email"
      onCancel={onClose}
      okText="Send test"
      cancelText="Cancel"
      confirmLoading={sending}
      okButtonProps={{ disabled: !/^[^@\s]+@[^@\s]+\.[^@\s]+$/.test(email.trim()) }}
      onOk={async () => {
        setSending(true);
        await onSend(email.trim());
        setSending(false);
      }}
    >
      <div className="space-y-2 text-sm">
        <div className="text-slate-400">Test emails use sample data for variables and do not create a conversation.</div>
        <Input value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" />
      </div>
    </Modal>
  );
}
