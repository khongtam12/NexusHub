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
  CONNECTED: { label: "Đã kết nối", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DISCONNECTED: { label: "Mất kết nối", dot: "bg-rose-400", text: "text-rose-300" },
  EXPIRED: { label: "Hết hạn xác thực", dot: "bg-rose-400", text: "text-rose-300" },
  ERROR: { label: "Lỗi kết nối", dot: "bg-rose-400", text: "text-rose-300" },
  PENDING: { label: "Đang chờ", dot: "bg-amber-400", text: "text-amber-200" },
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
    return <span className="text-xs text-[#6B7280]">Không dùng token</span>;
  }

  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const expiresAt = new Date(hasTz ? value : `${value}Z`);
  const hoursLeft = (expiresAt.getTime() - now) / MS_PER_HOUR;
  const label = expiresAt.toLocaleString("vi-VN");

  if (hoursLeft <= 0) {
    return (
      <Tooltip title="Token đã hết hạn — đây là nguyên nhân phổ biến khiến email ngừng đồng bộ.">
        <span className="inline-flex items-center rounded-md border border-rose-500/30 bg-rose-500/10 px-2 py-0.5 text-xs font-medium text-rose-300">
          Đã hết hạn · {label}
        </span>
      </Tooltip>
    );
  }
  if (hoursLeft <= TOKEN_EXPIRY_WARNING_HOURS) {
    return (
      <span className="inline-flex items-center rounded-md border border-amber-500/30 bg-amber-500/10 px-2 py-0.5 text-xs font-medium text-amber-200">
        Sắp hết hạn · {label}
      </span>
    );
  }
  return <span className="text-xs text-[#D1D7E0]">{label}</span>;
}

function ChannelStateBadge({ channel }: { channel: AdminChannelDiagnostics }) {
  if (channel.deletedAt) {
    return (
      <Tooltip title={`Đã xoá lúc ${formatDate(channel.deletedAt)}`}>
        <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-[#6B7280]">
          <span className="h-1.5 w-1.5 rounded-full bg-[#6B7280]" />
          Đã xoá
        </span>
      </Tooltip>
    );
  }
  return channel.active ? (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-[#D1D7E0]">
      <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
      Đang bật
    </span>
  ) : (
    <span className="inline-flex items-center gap-1.5 whitespace-nowrap text-xs text-amber-200">
      <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
      Đang tắt
    </span>
  );
}

const channelColumns: TableProps<AdminChannelDiagnostics>["columns"] = [
  {
    title: "Loại kênh",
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
    title: "Tên hiển thị",
    dataIndex: "displayName",
    key: "displayName",
    render: (name: string) => <span className="text-sm text-[#F5F6F8]">{name || "—"}</span>,
  },
  {
    title: "Trạng thái",
    key: "state",
    className: "whitespace-nowrap",
    render: (_: unknown, channel: AdminChannelDiagnostics) => (
      <ChannelStateBadge channel={channel} />
    ),
  },
  {
    title: "Lỗi nhận tin gần nhất",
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
      title: "Hộp thư",
      dataIndex: "mailboxEmail",
      key: "mailboxEmail",
      className: "whitespace-nowrap",
      render: (email: string) => <span className="text-sm text-[#F5F6F8]">{email}</span>,
    },
    {
      title: "Kết nối qua",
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
      title: "Trạng thái",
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
      title: "Hạn token",
      key: "tokenExpiresAt",
      className: "whitespace-nowrap",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => (
        <TokenExpiry value={mailbox.tokenExpiresAt} now={now} />
      ),
    },
    {
      title: "Kênh gắn kèm",
      key: "channel",
      className: "whitespace-nowrap",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => {
        if (!mailbox.channelId) {
          return <span className="text-xs text-[#6B7280]">Chưa gắn kênh</span>;
        }
        return mailbox.channelActive ? (
          <span className="inline-flex items-center gap-1.5 text-xs text-[#D1D7E0]">
            <span className="h-1.5 w-1.5 rounded-full bg-emerald-400" />
            Kênh đang bật
          </span>
        ) : (
          <span className="inline-flex items-center gap-1.5 text-xs text-amber-200">
            <span className="h-1.5 w-1.5 rounded-full bg-amber-400" />
            Kênh đang tắt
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
            error: err instanceof ApiError ? err.message : "Không tải được tình trạng kết nối",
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
          <h2 className="text-sm font-semibold text-[#F5F6F8]">Tình trạng kết nối kênh</h2>
          {summary && !data?.channelsUnavailable && (
            <span className="inline-flex items-center rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs text-[#9BA3B2]">
              {summary.activeCount}/{summary.liveCount} kênh bật
            </span>
          )}
          {summary && summary.errorCount + summary.mailboxIssues > 0 && (
            <span className="inline-flex items-center rounded-md border border-rose-500/30 bg-rose-500/10 px-2 py-0.5 text-xs font-medium text-rose-300">
              {summary.errorCount + summary.mailboxIssues} cảnh báo kết nối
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
          Làm mới
        </button>
      </div>

      <div className="p-5">
        <p className="mb-4 text-xs text-[#6B7280]">
          Kiểm tra trạng thái kết nối kênh và hộp thư của workspace (không phản ánh trạng thái gửi
          từng email riêng lẻ).
        </p>

        {loading && !data ? (
          <Skeleton active paragraph={{ rows: 4 }} />
        ) : error ? (
          <Alert
            type="error"
            showIcon
            title="Không tải được tình trạng kết nối"
            description={error}
            action={
              <button
                type="button"
                onClick={refresh}
                className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
              >
                Thử lại
              </button>
            }
          />
        ) : (
          data && (
            <div className="flex flex-col gap-6">
              <div>
                <div className="mb-2.5 flex items-baseline gap-2">
                  <h3 className="text-xs font-semibold uppercase tracking-wider text-[#9BA3B2]">
                    Kênh hội thoại
                  </h3>
                  {!data.channelsUnavailable && summary && (
                    <span className="text-xs text-[#6B7280]">
                      {summary.liveCount} đang cấu hình
                      {summary.deletedCount > 0 ? ` · ${summary.deletedCount} đã xoá` : ""}
                    </span>
                  )}
                </div>

                {data.channelsUnavailable ? (
                  <Alert
                    type="warning"
                    showIcon
                    title="Tạm thời chưa tải được danh sách kênh"
                    description="Dữ liệu kênh hội thoại hiện chưa sẵn sàng. Vui lòng bấm Làm mới sau ít phút."
                  />
                ) : data.channels.length === 0 ? (
                  <Empty
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                    description={
                      <span className="text-xs text-[#6B7280]">
                        Workspace chưa kết nối kênh nào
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
                    Hộp thư email đã kết nối
                  </h3>
                  {!data.mailboxesUnavailable && (
                    <span className="text-xs text-[#6B7280]">
                      {data.mailboxes.length} hộp thư
                    </span>
                  )}
                </div>

                {data.mailboxesUnavailable ? (
                  <Alert
                    type="warning"
                    showIcon
                    title="Tạm thời chưa tải được danh sách hộp thư"
                    description="Dữ liệu hộp thư email hiện chưa sẵn sàng. Vui lòng bấm Làm mới sau ít phút."
                  />
                ) : data.mailboxes.length === 0 ? (
                  <Empty
                    image={Empty.PRESENTED_IMAGE_SIMPLE}
                    description={
                      <span className="text-xs text-[#6B7280]">
                        Workspace chưa kết nối hộp thư nào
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
