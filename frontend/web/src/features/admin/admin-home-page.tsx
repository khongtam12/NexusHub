"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Alert, Button, Card, Col, Row, Skeleton, Statistic, Table, Tag, Typography } from "antd";
import { AlertOutlined, ReloadOutlined, WarningOutlined } from "@ant-design/icons";
import type { TableProps } from "antd";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditLogResponse,
  type AdminUserStatsResponse,
} from "@/services/admin.service";
import { adminTenantService, type AdminTenantStatsResponse } from "@/services/admin-tenant.service";
import { ACTION_LABEL, OUTCOME_COLOR, OUTCOME_LABEL } from "./admin-audit-log-page";

const { Title, Text } = Typography;

const RECENT_LOGS_SIZE = 10;

interface LoadState<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
}

function useAdminLoad<T>(loader: () => Promise<T>, errorMessage: string, refreshKey: number) {
  const [state, setState] = useState<LoadState<T>>({ data: null, loading: true, error: null });

  useEffect(() => {
    let cancelled = false;
    loader()
      .then((data) => {
        if (!cancelled) setState({ data, loading: false, error: null });
      })
      .catch((err: unknown) => {
        console.error(errorMessage, err);
        if (!cancelled) {
          setState((prev) => ({
            data: prev.data,
            loading: false,
            error: err instanceof ApiError ? err.message : errorMessage,
          }));
        }
      });
    return () => {
      cancelled = true;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [refreshKey]);

  return [state, setState] as const;
}

function BlockError({ message, onRetry }: { message: string; onRetry: () => void }) {
  return (
    <Alert
      type="error"
      showIcon
      message={message}
      action={
        <Button size="small" onClick={onRetry}>
          Thử lại
        </Button>
      }
    />
  );
}

function formatDate(value: string): string {
  return new Date(value).toLocaleString("vi-VN");
}

export function AdminHomePage() {
  const [refreshKey, setRefreshKey] = useState(0);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);

  const [users, setUsers] = useAdminLoad<AdminUserStatsResponse>(
    () => adminService.getUserStats(),
    "Không tải được số liệu người dùng",
    refreshKey
  );
  const [tenants, setTenants] = useAdminLoad<AdminTenantStatsResponse>(
    () => adminTenantService.getStats(),
    "Không tải được số liệu workspace",
    refreshKey
  );
  const [logs, setLogs] = useAdminLoad<AdminAuditLogResponse[]>(
    () => adminService.listAuditLogs({ page: 0, size: RECENT_LOGS_SIZE }).then((page) => page.content),
    "Không tải được hoạt động gần đây",
    refreshKey
  );

  const refresh = () => {
    const loading = { loading: true, error: null };
    setUsers((prev) => ({ ...prev, ...loading }));
    setTenants((prev) => ({ ...prev, ...loading }));
    setLogs((prev) => ({ ...prev, ...loading }));
    setUpdatedAt(new Date());
    setRefreshKey((key) => key + 1);
  };

  const logColumns: TableProps<AdminAuditLogResponse>["columns"] = [
    { title: "Thời điểm", dataIndex: "createdAt", key: "createdAt", render: formatDate },
    {
      title: "Người thực hiện",
      key: "actor",
      render: (_, record) => record.actorEmail ?? "—",
    },
    {
      title: "Hành động",
      dataIndex: "action",
      key: "action",
      render: (action: AdminAuditLogResponse["action"]) => ACTION_LABEL[action] ?? action,
    },
    {
      title: "Kết quả",
      dataIndex: "outcome",
      key: "outcome",
      render: (outcome: AdminAuditLogResponse["outcome"]) => (
        <Tag color={OUTCOME_COLOR[outcome]}>{OUTCOME_LABEL[outcome]}</Tag>
      ),
    },
  ];

  return (
    <div className="flex flex-col gap-4">
      <div className="flex items-center justify-between gap-3">
        <Title level={3} className="!mb-0 !text-white">
          Tổng quan
        </Title>
        <div className="flex items-center gap-3">
          {updatedAt && <Text type="secondary">Cập nhật lúc {updatedAt.toLocaleTimeString("vi-VN")}</Text>}
          <Button icon={<ReloadOutlined />} onClick={refresh}>
            Làm mới
          </Button>
        </div>
      </div>

      {/* Quick Alert Banner for Pending/Degraded Actions */}
      {((tenants.data && (tenants.data.byStatus.SUSPENDED > 0 || tenants.data.byStatus.DELETING > 0)) ||
        (users.data && (users.data.byStatus.SUSPENDED > 0 || users.data.byStatus.PENDING_VERIFICATION > 0))) && (
        <Alert
          type="warning"
          showIcon
          icon={<WarningOutlined />}
          message="Hạng mục cần chú ý vận hành"
          description={
            <div className="flex flex-wrap items-center gap-4 text-xs">
              {users.data?.byStatus.PENDING_VERIFICATION ? (
                <span>
                  • <b>{users.data.byStatus.PENDING_VERIFICATION}</b> người dùng đang chờ xác minh (
                  <Link href="/admin/users?status=PENDING_VERIFICATION" className="underline">
                    Xem
                  </Link>
                  )
                </span>
              ) : null}
              {users.data?.byStatus.SUSPENDED ? (
                <span>
                  • <b>{users.data.byStatus.SUSPENDED}</b> người dùng đang bị khoá (
                  <Link href="/admin/users?status=SUSPENDED" className="underline">
                    Xem
                  </Link>
                  )
                </span>
              ) : null}
              {tenants.data?.byStatus.SUSPENDED ? (
                <span>
                  • <b>{tenants.data.byStatus.SUSPENDED}</b> workspace đang bị khoá (
                  <Link href="/admin/tenants?status=SUSPENDED" className="underline">
                    Xem
                  </Link>
                  )
                </span>
              ) : null}
              {tenants.data?.byStatus.DELETING ? (
                <span>
                  • <b>{tenants.data.byStatus.DELETING}</b> workspace đang chờ xoá vĩnh viễn (
                  <Link href="/admin/tenants?status=DELETING" className="underline">
                    Xem
                  </Link>
                  )
                </span>
              ) : null}
            </div>
          }
        />
      )}

      <Row gutter={[16, 16]}>
        <Col xs={24} lg={12}>
          <Card title="Người dùng">
            {users.error && <BlockError message={users.error} onRetry={refresh} />}
            {users.loading && !users.data && <Skeleton active paragraph={{ rows: 2 }} />}
            {users.data && (
              <>
                <Row gutter={[16, 16]}>
                  <Col span={6}>
                    <Statistic title="Tổng" value={users.data.total} />
                  </Col>
                  <Col span={6}>
                    <Statistic title="Hoạt động" value={users.data.byStatus.ACTIVE} />
                  </Col>
                  <Col span={6}>
                    <Statistic
                      title={<Link href="/admin/users?status=SUSPENDED">Đã khoá</Link>}
                      value={users.data.byStatus.SUSPENDED}
                    />
                  </Col>
                  <Col span={6}>
                    <Statistic title="Chờ xác minh" value={users.data.byStatus.PENDING_VERIFICATION} />
                  </Col>
                </Row>
                <Text type="secondary" className="mt-3 block">
                  Tài khoản vận hành: {users.data.byRole.SUPER_ADMIN} SUPER_ADMIN,{" "}
                  {users.data.byRole.SUPPORT_ADMIN} SUPPORT_ADMIN
                </Text>
              </>
            )}
          </Card>
        </Col>

        <Col xs={24} lg={12}>
          <Card title="Workspace">
            {tenants.error && <BlockError message={tenants.error} onRetry={refresh} />}
            {tenants.loading && !tenants.data && <Skeleton active paragraph={{ rows: 2 }} />}
            {tenants.data && (
              <Row gutter={[16, 16]}>
                <Col span={6}>
                  <Statistic title="Tổng" value={tenants.data.total} />
                </Col>
                <Col span={6}>
                  <Statistic title="Hoạt động" value={tenants.data.byStatus.ACTIVE} />
                </Col>
                <Col span={6}>
                  <Statistic
                    title={<Link href="/admin/tenants?status=SUSPENDED">Đã khoá</Link>}
                    value={tenants.data.byStatus.SUSPENDED}
                  />
                </Col>
                <Col span={6}>
                  <Statistic
                    title={<Link href="/admin/tenants?status=DELETING">Chờ xoá</Link>}
                    value={tenants.data.byStatus.DELETING}
                  />
                </Col>
              </Row>
            )}
          </Card>
        </Col>
      </Row>

      <Card title="Đăng ký mới">
        {(users.error || tenants.error) && !(users.data && tenants.data) && (
          <Text type="secondary">Chưa có số liệu do một trong hai khối phía trên bị lỗi.</Text>
        )}
        {users.data && tenants.data && (
          <>
            <Row gutter={[16, 16]}>
              <Col xs={12} md={6}>
                <Statistic title="Người dùng, 7 ngày" value={users.data.createdLast7Days} />
              </Col>
              <Col xs={12} md={6}>
                <Statistic title="Người dùng, 30 ngày" value={users.data.createdLast30Days} />
              </Col>
              <Col xs={12} md={6}>
                <Statistic title="Workspace, 7 ngày" value={tenants.data.createdLast7Days} />
              </Col>
              <Col xs={12} md={6}>
                <Statistic title="Workspace, 30 ngày" value={tenants.data.createdLast30Days} />
              </Col>
            </Row>
            <Text type="secondary" className="mt-3 block">
              Không tính tài khoản và workspace cũ chưa ghi ngày tạo.
            </Text>
          </>
        )}
      </Card>

      <Card
        title="Hoạt động admin gần đây"
        extra={<Link href="/admin/audit-logs">Xem tất cả</Link>}
      >
        {logs.error && <BlockError message={logs.error} onRetry={refresh} />}
        {logs.loading && !logs.data && <Skeleton active paragraph={{ rows: 4 }} />}
        {logs.data && (
          <Table<AdminAuditLogResponse>
            rowKey="id"
            size="small"
            pagination={false}
            columns={logColumns}
            dataSource={logs.data}
            locale={{ emptyText: "Chưa có hoạt động nào" }}
            rowClassName={(record) => (record.outcome !== "SUCCESS" ? "bg-red-500/5" : "")}
          />
        )}
      </Card>
    </div>
  );
}
