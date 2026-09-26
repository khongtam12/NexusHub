"use client";

import { useEffect, useState } from "react";
import { Alert, Button, Card, Empty, Skeleton, Table, Tag, Tooltip, Typography } from "antd";
import { ReloadOutlined } from "@ant-design/icons";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminChannelDiagnostics,
  type AdminMailboxDiagnostics,
  type AdminTenantDiagnosticsResponse,
} from "@/services/admin-tenant.service";

const { Text } = Typography;

/** Dưới mốc này coi là sắp hết hạn để admin kịp xử lý trước khi mail ngừng về. */
const TOKEN_EXPIRY_WARNING_HOURS = 24;

const MS_PER_HOUR = 3_600_000;

interface DiagnosticsState {
  data: AdminTenantDiagnosticsResponse | null;
  loading: boolean;
  error: string | null;
  /** Mốc "bây giờ" chốt lúc tải xong, để phần render không gọi Date.now(). */
  loadedAt: number | null;
}

function formatDate(value: string | null): string {
  return value ? new Date(value).toLocaleString("vi-VN") : "—";
}

function TokenExpiry({ value, now }: { value: string | null; now: number }) {
  // Kết nối bằng mật khẩu (IMAP/SMTP) không có token nên không có hạn — khác hẳn "hạn bị thiếu".
  if (!value) {
    return <Text type="secondary">Không dùng token</Text>;
  }

  const expiresAt = new Date(value);
  const hoursLeft = (expiresAt.getTime() - now) / MS_PER_HOUR;
  const label = expiresAt.toLocaleString("vi-VN");

  if (hoursLeft <= 0) {
    return (
      <Tooltip title="Token đã hết hạn. Đây là nguyên nhân hay gặp nhất khiến mail ngừng về mà không có thông báo nào.">
        <Tag color="red">Đã hết hạn · {label}</Tag>
      </Tooltip>
    );
  }
  if (hoursLeft <= TOKEN_EXPIRY_WARNING_HOURS) {
    return <Tag color="orange">Sắp hết hạn · {label}</Tag>;
  }
  return <Tag color="green">{label}</Tag>;
}

function ChannelStateTag({ channel }: { channel: AdminChannelDiagnostics }) {
  if (channel.deletedAt) {
    return (
      <Tooltip title={`Đã xoá lúc ${formatDate(channel.deletedAt)}`}>
        <Tag color="default">Đã xoá</Tag>
      </Tooltip>
    );
  }
  return channel.active ? <Tag color="green">Đang bật</Tag> : <Tag color="orange">Đang tắt</Tag>;
}

const channelColumns = [
  { title: "Loại kênh", dataIndex: "channelType", key: "channelType" },
  { title: "Tên hiển thị", dataIndex: "displayName", key: "displayName" },
  {
    title: "Trạng thái",
    key: "state",
    render: (_: unknown, channel: AdminChannelDiagnostics) => <ChannelStateTag channel={channel} />,
  },
  {
    title: "Lỗi nhận tin gần nhất",
    key: "lastInboundError",
    render: (_: unknown, channel: AdminChannelDiagnostics) =>
      channel.lastInboundError ? (
        <div className="flex flex-col">
          <Text type="danger">{channel.lastInboundError}</Text>
          <Text type="secondary" className="text-xs">
            {formatDate(channel.lastInboundErrorAt)}
          </Text>
        </div>
      ) : (
        <Text type="secondary">—</Text>
      ),
  },
];

function buildMailboxColumns(now: number) {
  return [
    { title: "Hộp thư", dataIndex: "mailboxEmail", key: "mailboxEmail" },
    {
      title: "Kết nối qua",
      key: "provider",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => {
        const inbound = mailbox.inboundProvider ?? mailbox.provider;
        const outbound = mailbox.outboundProvider;
        return outbound && outbound !== inbound ? `${inbound} → ${outbound}` : inbound;
      },
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      render: (status: string) => (
        <Tag color={status === "CONNECTED" ? "green" : "orange"}>{status}</Tag>
      ),
    },
    {
      title: "Hạn token",
      key: "tokenExpiresAt",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => (
        <TokenExpiry value={mailbox.tokenExpiresAt} now={now} />
      ),
    },
    {
      title: "Kênh gắn kèm",
      key: "channel",
      render: (_: unknown, mailbox: AdminMailboxDiagnostics) => {
        if (!mailbox.channelId) {
          return <Text type="secondary">Chưa gắn kênh</Text>;
        }
        return mailbox.channelActive ? (
          <Tag color="green">Kênh đang bật</Tag>
        ) : (
          <Tag color="orange">Kênh đang tắt</Tag>
        );
      },
    },
  ];
}

/**
 * Tình trạng kết nối kênh của một tenant. Tải độc lập với phần còn lại của trang chi tiết: hai
 * service nguồn có thể chết mà không được làm hỏng cả trang.
 *
 * Phạm vi có giới hạn thật, đã ghi rõ trên giao diện: khối này trả lời "kênh có kết nối được
 * không", KHÔNG trả lời "một tin nhắn cụ thể có tới khách không". Lịch sử gửi tin chỉ tồn tại cho
 * Telegram và không gắn được vào tenant, còn kết quả gửi email thì không được lưu ở đâu cả.
 *
 * State chỉ đặt trong callback bất đồng bộ, không đặt đồng bộ trong effect; loading khi bấm làm
 * mới đặt ở trình xử lý sự kiện — cùng cách admin-home-page.tsx đã làm.
 */
export function TenantConnectionHealthCard({ tenantId }: { tenantId: string }) {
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
        }
      })
      .catch((err: unknown) => {
        console.error("Failed to load tenant connection health", err);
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
  }, [tenantId, refreshKey]);

  const refresh = () => {
    setState((prev) => ({ ...prev, loading: true }));
    setRefreshKey((key) => key + 1);
  };

  const { data, loading, error, loadedAt } = state;
  const liveChannels = data?.channels.filter((channel) => !channel.deletedAt) ?? [];
  const deletedChannelCount = (data?.channels.length ?? 0) - liveChannels.length;

  return (
    <Card
      title="Tình trạng kết nối kênh"
      extra={
        <Button size="small" icon={<ReloadOutlined />} onClick={refresh} loading={loading}>
          Làm mới
        </Button>
      }
    >
      <p className="!mb-4 text-xs text-white/40">
        Khối này cho biết kênh của workspace có kết nối được không. Nó không cho biết một tin nhắn cụ
        thể đã tới khách hay chưa — hệ thống hiện không lưu kết quả gửi của kênh email.
      </p>

      {loading && !data ? (
        <Skeleton active paragraph={{ rows: 4 }} />
      ) : error ? (
        <Alert
          type="error"
          showIcon
          message="Không tải được tình trạng kết nối"
          description={error}
          action={
            <Button size="small" onClick={refresh}>
              Thử lại
            </Button>
          }
        />
      ) : (
        data && (
          <div className="flex flex-col gap-6">
            <section>
              <div className="mb-2 flex items-baseline gap-2">
                <Text strong className="!text-white">
                  Kênh
                </Text>
                {!data.channelsUnavailable && (
                  <Text type="secondary" className="text-xs">
                    {liveChannels.length} đang dùng
                    {deletedChannelCount > 0 && `, ${deletedChannelCount} đã xoá`}
                  </Text>
                )}
              </div>

              {data.channelsUnavailable ? (
                <Alert
                  type="warning"
                  showIcon
                  message="Không lấy được danh sách kênh"
                  description="channel-service không phản hồi. Đây không có nghĩa là workspace chưa có kênh nào."
                />
              ) : data.channels.length === 0 ? (
                <Empty description="Workspace này chưa kết nối kênh nào" />
              ) : (
                <Table<AdminChannelDiagnostics>
                  rowKey="id"
                  size="small"
                  pagination={false}
                  columns={channelColumns}
                  dataSource={data.channels}
                />
              )}
            </section>

            <section>
              <Text strong className="!mb-2 block !text-white">
                Hộp thư email đã kết nối
              </Text>

              {data.mailboxesUnavailable ? (
                <Alert
                  type="warning"
                  showIcon
                  message="Không lấy được danh sách hộp thư"
                  description="notification-service không phản hồi. Đây không có nghĩa là workspace chưa kết nối hộp thư nào."
                />
              ) : data.mailboxes.length === 0 ? (
                <Empty description="Workspace này chưa kết nối hộp thư nào" />
              ) : (
                <Table<AdminMailboxDiagnostics>
                  rowKey="id"
                  size="small"
                  pagination={false}
                  columns={buildMailboxColumns(loadedAt ?? 0)}
                  dataSource={data.mailboxes}
                />
              )}
            </section>
          </div>
        )
      )}
    </Card>
  );
}
