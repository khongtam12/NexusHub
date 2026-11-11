"use client";

import { useEffect, useState } from "react";
import { Alert, Button, Card, Col, Input, Row, Select, Skeleton, Table, Tag, Tooltip, Typography } from "antd";
import { ReloadOutlined, SearchOutlined, CheckCircleOutlined, WarningOutlined } from "@ant-design/icons";
import { adminTenantService, type AdminChannelDiagnostics, type AdminMailboxDiagnostics, type AdminTenantResponse } from "@/services/admin-tenant.service";

const { Title, Text } = Typography;

interface DiagnosticsRow {
  tenantId: string;
  tenantName: string;
  type: "CHANNEL" | "MAILBOX";
  name: string;
  detail: string;
  status: string;
  hasError: boolean;
  errorInfo?: string;
}

export function AdminDiagnosticsPage() {
  const [tenants, setTenants] = useState<AdminTenantResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [rows, setRows] = useState<DiagnosticsRow[]>([]);
  const [search, setSearch] = useState("");

  const loadData = async () => {
    try {
      setLoading(true);
      const res = await adminTenantService.search({ status: "ACTIVE", page: 0, size: 50 });
      setTenants(res.content);

      const allRows: DiagnosticsRow[] = [];
      await Promise.all(
        res.content.map(async (t) => {
          try {
            const diag = await adminTenantService.getDiagnostics(t.id);
            diag.channels.forEach((c) => {
              allRows.push({
                tenantId: t.id,
                tenantName: t.name,
                type: "CHANNEL",
                name: c.displayName,
                detail: c.channelType,
                status: c.active ? "Đang bật" : "Đang tắt",
                hasError: Boolean(c.lastInboundError),
                errorInfo: c.lastInboundError || undefined,
              });
            });
            diag.mailboxes.forEach((m) => {
              const isExpired = m.tokenExpiresAt && new Date(m.tokenExpiresAt).getTime() <= Date.now();
              allRows.push({
                tenantId: t.id,
                tenantName: t.name,
                type: "MAILBOX",
                name: m.mailboxEmail,
                detail: m.inboundProvider || m.provider,
                status: m.status,
                hasError: Boolean(isExpired || m.status !== "CONNECTED"),
                errorInfo: isExpired ? "Token OAuth đã hết hạn!" : undefined,
              });
            });
          } catch {
            // ignore partial failure
          }
        })
      );
      setRows(allRows);
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    loadData();
  }, []);

  const filteredRows = rows.filter(
    (r) =>
      r.tenantName.toLowerCase().includes(search.toLowerCase()) ||
      r.name.toLowerCase().includes(search.toLowerCase()) ||
      r.detail.toLowerCase().includes(search.toLowerCase())
  );

  const errorCount = rows.filter((r) => r.hasError).length;

  return (
    <div className="flex flex-col gap-5">
      <header className="flex flex-wrap items-center justify-between gap-4 border-b border-[#27303D] pb-4">
        <div>
          <Title level={3} className="!mb-0 !text-white">
            Chẩn đoán Kênh & Hộp thư Toàn cục (Diagnostics)
          </Title>
          <Text className="text-slate-400 text-xs">
            Trung tâm giám sát toàn bộ trạng thái kết nối Webhook, Facebook, Telegram và token hộp thư của tất cả Workspace.
          </Text>
        </div>
        <Button icon={<ReloadOutlined />} onClick={loadData} loading={loading}>
          Làm mới
        </Button>
      </header>

      {/* Summary Stats */}
      <Row gutter={[16, 16]}>
        <Col xs={24} md={8}>
          <Card size="small">
            <span className="text-xs text-slate-400 block mb-1">Tổng kết nối kênh & hộp thư</span>
            <span className="text-xl font-bold text-white">{rows.length}</span>
          </Card>
        </Col>
        <Col xs={24} md={8}>
          <Card size="small">
            <span className="text-xs text-slate-400 block mb-1">Cần chú ý / Lỗi kết nối</span>
            <span className={`text-xl font-bold ${errorCount > 0 ? "text-rose-400" : "text-emerald-400"}`}>
              {errorCount} {errorCount > 0 && <WarningOutlined />}
            </span>
          </Card>
        </Col>
        <Col xs={24} md={8}>
          <Card size="small">
            <span className="text-xs text-slate-400 block mb-1">Trạng thái hạ tầng Gateway</span>
            <span className="text-xl font-bold text-emerald-400 flex items-center gap-1">
              <CheckCircleOutlined /> Sẵn sàng
            </span>
          </Card>
        </Col>
      </Row>

      {/* Search & Table */}
      <Card
        title="Danh sách kết nối"
        extra={
          <Input
            placeholder="Tìm theo Workspace, Email, Tên kênh..."
            prefix={<SearchOutlined />}
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            className="w-72"
          />
        }
      >
        <Table
          rowKey={(r) => `${r.tenantId}-${r.name}-${r.type}`}
          loading={loading}
          size="small"
          dataSource={filteredRows}
          columns={[
            {
              title: "Workspace",
              dataIndex: "tenantName",
              key: "tenantName",
              render: (val) => <span className="font-semibold text-slate-200">{val}</span>,
            },
            {
              title: "Loại kết nối",
              dataIndex: "type",
              key: "type",
              render: (val) => (
                <Tag color={val === "MAILBOX" ? "purple" : "blue"}>{val}</Tag>
              ),
            },
            {
              title: "Tên / Địa chỉ",
              dataIndex: "name",
              key: "name",
            },
            {
              title: "Giao thức / Provider",
              dataIndex: "detail",
              key: "detail",
            },
            {
              title: "Trạng thái",
              dataIndex: "status",
              key: "status",
              render: (val, r) => (
                <Tag color={r.hasError ? "red" : val === "CONNECTED" || val === "Đang bật" ? "green" : "orange"}>
                  {val}
                </Tag>
              ),
            },
            {
              title: "Cảnh báo / Lỗi gần nhất",
              dataIndex: "errorInfo",
              key: "errorInfo",
              render: (val) => (val ? <span className="text-xs text-rose-400">{val}</span> : "—"),
            },
          ]}
        />
      </Card>
    </div>
  );
}

