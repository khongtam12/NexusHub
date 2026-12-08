"use client";

import { useEffect, useMemo, useState } from "react";
import { Alert, Empty, Skeleton, Table, Tooltip } from "antd";
import type { TableProps } from "antd";
import { RefreshCw } from "lucide-react";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminChannelDiagnostics,
  type AdminMailboxDiagnostics,
  type AdminTenantDiagnosticsResponse,
} from "@/services/admin-tenant.service";

const TOKEN_EXPIRY_WARNING_HOURS = 24;
const MS_PER_HOUR = 3_600_000;

const CHANNEL_TYPE_LABEL: Record<string, string> = {
  EMAIL: "Email",
  FB_MESSENGER: "Facebook Messenger",
  FACEBOOK: "Facebook Messenger",
  TELEGRAM: "Telegram",
  WEB_WIDGET: "Web Widget",
  ZALO: "Zalo OA",
  ZALO_BOT: "Zalo Bot",
  WHATSAPP: "WhatsApp",
};

const MAILBOX_STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  CONNECTED: { label: "Connected", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DISCONNECTED: { label: "Disconnected", dot: "bg-rose-400", text: "text-rose-300" },
  EXPIRED: { label: "Authorization expired", dot: "bg-rose-400", text: "text-rose-300" },
  ERROR: { label: "Connection error", dot: "bg-rose-400", text: "text-rose-300" },
  PENDING: { label: "Pending", dot: "bg-amber-400", text: "text-amber-200" },
};

interface DiagnosticsState {
  data: AdminTenantDiagnosticsResponse | null;
  loading: boolean;
  error: string | null;
  loadedAt: number | null;
}

function formatDate(value: string | null): string {
  if (!value) return "—";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

function TokenExpiry({ value, now }: { value: string | null; now: number }) {
  if (!value) {
    return <span className="text-xs text-[#6B7280]">No token used</span>;
  }

  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const expiresAt = new Date(hasTz ? value : `${value}Z`);
  const hoursLeft = (expiresAt.getTime() - now) / MS_PER_HOUR;
  const label = expiresAt.toLocaleString("vi-VN");

  if (hoursLeft <= 0) {
    return (
      <Tooltip title="The token has expired — this is a common reason email stops syncing.">
        <span className="inline-flex items-center rounded-md border border-rose-500/30 bg-rose-500/10 px-2 py-0.5 text-xs font-medium text-rose-300">
          Expired · {label}
        </span>
      </Tooltip>
    );
  }
  if (hoursLeft <= TOKEN_EXPIRY_WARNING_HOURS) {
    return (
      <span className="inline-flex items-center rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-xs font-medium text-amber-200">
        Expiring soon · {label}
      </span>
    );
  }
  return <span className="text-xs text-[#D1D7E0]">{label}</span>;
}

function ChannelStateBadge({ channel }: { channel: AdminChannelDiagnostics }) {
  if (channel.deletedAt) {
    return (
      <Tooltip title={`Deleted at ${formatDate(channel.deletedAt)}`}>
        <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-[#6B7280]">
          <span className="h-1.5 w-1.5 rounded-full bg-[#6B7280]" />
          Deleted
        </span>
      </Tooltip>
    );
  }
  return channel.active ? (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-[#D1D7E0]">
      <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
      On
    </span>
  ) : (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-amber-200">
      <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
      Off
    </span>
  );
}

const channelColumns: TableProps<AdminChannelDiagnostics>["columns"] = [
  {
    title: "Channel type",
    dataIndex: "channelType",
    key: "channelType",
    className: "whitespace-nowrap",
    render: (type: string) => (
      <span className="inline-flex items-center rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs font-medium text-[#D1D7E0]">
        {CHANNEL_TYPE_LABEL[type] ?? type}
      </span>
    ),
  },
  {
    title: "Display name",
    dataIndex: "displayName",
    key: "displayName",
    render: (name: string) => <span className="text-sm text-[#F5F6F8]">{name || "—"}</span>,
  },
  {
    title: "Status",
    key: "state",
    className: "whitespace-nowrap",
    render: (_: unknown, channel: AdminChannelDiagnostics) => (
      <ChannelStateBadge channel={channel} />
    ),
  },
  {
    title: "Latest inbound error",
    key: "lastInboundError",
    render: (_: unknown, channel: AdminChannelDiagnostics) =>
      channel.lastInboundError ? (
        <div className="flex flex-col gap-0.5">
          <span className="text-xs text-rose-300">{channel.lastInboundError}</span>
          <span className="text-[11px] text-[#6B7280]">
            {formatDate(channel.lastInboundErrorAt)}
          </span>
        </div>
      ) : (
        <span className="text-xs text-[#6B7280]">—</span>
      ),
  },
];

function buildMailboxColumns(now: number): TableProps<AdminMailboxDiagnostics>["columns"] {
  return [
    {
      title: "Mailbox",
      dataIndex: "mailboxEmail",
      key: "mailboxEmail",
      className: "whitespace-nowrap",
      render: (email: string) => <span className="text-sm text-[#F5F6F8]">{email}</span>,
    },
    {
      title: "Connected via",
      key: "provider",
      className: "whitespace-nowrap",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => {
        const inbound = mailbox.inboundProvider ?? mailbox.provider;
        const outbound = mailbox.outboundProvider;
        const text = outbound && outbound !== inbound ? `${inbound} → ${outbound}` : inbound;
        return <span className="font-mono text-xs text-[#9BA3B2]">{text}</span>;
      },
    },
    {
      title: "Status",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      render: (status: string) => {
        const meta = MAILBOX_STATUS_META[status] ?? {
          label: status,
          dot: "bg-amber-400",
          text: "text-amber-200",
        };
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Token expiry",
      key: "tokenExpiresAt",
      className: "whitespace-nowrap",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => (
        <TokenExpiry value={mailbox.tokenExpiresAt} now={now} />
      ),
    },
    {
      title: "Linked channel",
      key: "channel",
      className: "whitespace-nowrap",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => {
        if (!mailbox.channelId) {
          return <span className="text-xs text-[#6B7280]">No linked channel</span>;
        }
        return mailbox.channelActive ? (
          <span className="inline-flex items-center gap-1.5 text-xs text-[#D1D7E0]">
            <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
            Channel on
          </span>
        ) : (
          <span className="inline-flex items-center gap-1.5 text-xs text-amber-200">
            <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
            Channel off
          </span>
        );
      },
    },
  ];
}

export function TenantConnectionHealthCard({
  tenantId,
  onDiagnosticsLoaded,
}: {
  tenantId: string;
  onDiagnosticsLoaded?: (data: AdminTenantDiagnosticsResponse) => void;
}) {
  const [refreshKey, setRefreshKey] = useState(0);
  const [state, setState] = useState<DiagnosticsState>({
    data: null,
    loading: true,
    error: null,
    loadedAt: null,
  });

  useEffect(() => {
    let cancelled = false;
    adminTenantService
      .getDiagnostics(tenantId)
      .then((data) => {
        if (!cancelled) {
          setState({ data, loading: false, error: null, loadedAt: Date.now() });
          onDiagnosticsLoaded?.(data);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setState((prev) => ({
            ...prev,
            loading: false,
            error: err instanceof ApiError ? err.message : "Couldn't load connection status",
          }));
        }
      });
    return () => {
      cancelled = true;
    };
  }, [tenantId, refreshKey, onDiagnosticsLoaded]);

  const refresh = () => {
    setState((prev) => ({ ...prev, loading: true }));
    setRefreshKey((key) => key + 1);
  };

  const { data, loading, error, loadedAt } = state;

  const summary = useMemo(() => {
    if (!data) return null;
    const liveChannels = data.channels.filter((c) => !c.deletedAt);
    const activeChannels = liveChannels.filter((c) => c.active);
    const deletedCount = data.channels.length - liveChannels.length;
    const errorCount = liveChannels.filter((c) => Boolean(c.lastInboundError)).length;
    const mailboxIssues = data.mailboxes.filter((m) => {
      if (m.status !== "CONNECTED") return true;
      if (!m.tokenExpiresAt || loadedAt === null) return false;
      const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(m.tokenExpiresAt);
      const exp = new Date(hasTz ? m.tokenExpiresAt : `${m.tokenExpiresAt}Z`).getTime();
      return exp <= loadedAt + TOKEN_EXPIRY_WARNING_HOURS * MS_PER_HOUR;
    }).length;
    return {
      liveCount: liveChannels.length,
      activeCount: activeChannels.length,
      deletedCount,
      errorCount,
      mailboxIssues,
    };
  }, [data, loadedAt]);

  return (
    <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[0.06] px-5 py-4">
        <div className="flex flex-wrap items-center gap-2.5">
          <h2 className="text-sm font-semibold text-[#F5F6F8]">Channel connection status</h2>
          {summary && !data?.channelsUnavailable && (
            <span className="inline-flex items-center rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs text-[#9BA3B2]">
              {summary.activeCount}/{summary.liveCount} channels on
            </span>
          )}
          {summary && summary.errorCount + summary.mailboxIssues > 0 && (
            <span className="inline-flex items-center rounded-md border border-rose-500/30 bg-rose-500/10 px-2 py-0.5 text-xs font-medium text-rose-300">
              {summary.errorCount + summary.mailboxIssues} connection warnings
            </span>
          )}
        </div>

        <button
          type="button"
          onClick={refresh}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-2.5 py-1.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05] disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          Refresh
        </button>
      </div>

      <div className="p-5">
        <p className="mb-4 text-xs text-[#6B7280]">
          Checks the connection status of the workspace's channels and mailboxes (it doesn't reflect the delivery
          status of individual emails).
        </p>

        {loading && !data ? (
          <Skeleton active paragraph={{ rows: 4 }} />
        ) : error ? (
          <Alert
            type="error"
            showIcon
            title="Couldn't load connection status"
            description={error}
            action={
              <button
                type="button"
                onClick={refresh}
                className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
              >
                Retry
              </button>
            }
          />
        ) : (
          data && (
            <div className="flex flex-col gap-6">
              <div>
                <div className="mb-2.5 flex items-baseline gap-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-[#9BA3B2]">
                    Conversation channels
                  </h3>
                  {!data.channelsUnavailable && summary && (
                    <span className="text-xs text-[#6B7280]">
                      {summary.liveCount} configured
                      {summary.deletedCount > 0 ? ` · ${summary.deletedCount} deleted` : ""}
                    </span>
                  )}
                </div>

                {data.channelsUnavailable ? (
                  <Alert
                    type="warning"
                    showIcon
                    title="Couldn't load the channel list right now"
                    description="Channel data isn't available yet. Click Refresh in a few minutes."
                  />
                ) : data.channels.length === 0 ? (
                  <Empty
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                    description={
                      <span className="text-xs text-[#6B7280]">
                        This workspace hasn't connected any channels
                      </span>
                    }
                  />
                ) : (
                  <Table<AdminChannelDiagnostics>
                    rowKey="id"
                    size="small"
                    pagination={false}
                    scroll={{ x: "max-content" }}
                    columns={channelColumns}
                    dataSource={data.channels}
                  />
                )}
              </div>

              <div>
                <div className="mb-2.5 flex items-baseline gap-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-[#9BA3B2]">
                    Connected email mailboxes
                  </h3>
                  {!data.mailboxesUnavailable && (
                    <span className="text-xs text-[#6B7280]">
                      {data.mailboxes.length} mailboxes
                    </span>
                  )}
                </div>

                {data.mailboxesUnavailable ? (
                  <Alert
                    type="warning"
                    showIcon
                    title="Couldn't load the mailbox list right now"
                    description="Mailbox data isn't available yet. Click Refresh in a few minutes."
                  />
                ) : data.mailboxes.length === 0 ? (
                  <Empty
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                    description={
                      <span className="text-xs text-[#6B7280]">
                        This workspace hasn't connected any mailboxes
                      </span>
                    }
                  />
                ) : (
                  <Table<AdminMailboxDiagnostics>
                    rowKey="id"
                    size="small"
                    pagination={false}
                    scroll={{ x: "max-content" }}
                    columns={buildMailboxColumns(loadedAt ?? 0)}
                    dataSource={data.mailboxes}
                  />
                )}
              </div>
            </div>
          )
        )}
      </div>
    </section>
  );
}
