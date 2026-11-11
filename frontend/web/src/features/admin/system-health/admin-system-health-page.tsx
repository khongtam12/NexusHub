"use client";

import { useEffect, useState, useCallback } from "react";
import {
  Card,
  Row,
  Col,
  Tag,
  Button,
  Table,
  Progress,
  Typography,
  Switch,
  Space,
  Alert,
  Spin,
} from "antd";
import {
  ReloadOutlined,
  CheckCircleOutlined,
  CloseCircleOutlined,
  ExclamationCircleOutlined,
  CloudServerOutlined,
  DatabaseOutlined,
  DashboardOutlined,
  FieldTimeOutlined,
} from "@ant-design/icons";
import {
  adminSystemHealthService,
  type SystemHealthResponse,
  type DatabaseHealthItem,
  type ServiceHealthItem,
} from "@/services/admin-system-health.service";

const { Title, Text } = Typography;

export function AdminSystemHealthPage() {
  const [health, setHealth] = useState<SystemHealthResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [autoRefresh, setAutoRefresh] = useState(false);
  const [lastUpdated, setLastUpdated] = useState<Date>(new Date());

  const fetchHealth = useCallback(async (isSilent = false) => {
    if (!isSilent) setLoading(true);
    try {
      const data = await adminSystemHealthService.getSystemHealth();
      setHealth(data);
      setLastUpdated(new Date());
    } catch (err) {
      console.error("Failed to load system health", err);
    } finally {
      if (!isSilent) setLoading(false);
    }
  }, []);

  useEffect(() => {
    fetchHealth();
  }, [fetchHealth]);

  useEffect(() => {
    if (!autoRefresh) return;
    const interval = setInterval(() => {
      fetchHealth(true);
    }, 15000);
    return () => clearInterval(interval);
  }, [autoRefresh, fetchHealth]);

  const formatUptime = (seconds: number) => {
    const d = Math.floor(seconds / 86400);
    const h = Math.floor((seconds % 86400) / 3600);
    const m = Math.floor((seconds % 3600) / 60);
    const s = seconds % 60;
    if (d > 0) return `${d}d ${h}h ${m}m`;
    if (h > 0) return `${h}h ${m}m`;
    return `${m}m ${s}s`;
  };

  const servicesUpCount = health?.services?.filter((s) => s.status === "UP").length || 0;
  const totalServices = health?.services?.length || 0;
  const dbsUpCount = health?.databases?.filter((d) => d.status === "UP").length || 0;
  const totalDbs = health?.databases?.length || 0;

  const heapPercent = health?.jvm?.heapMaxMb
    ? Math.round((health.jvm.heapUsedMb / health.jvm.heapMaxMb) * 100)
    : 0;

  const dbColumns = [
    {
      title: "Hạ tầng / Lưu trữ",
      dataIndex: "name",
      key: "name",
      render: (name: string) => (
        <Space orientation="horizontal">
          <DatabaseOutlined className="text-blue-400" />
          <Text strong className="!text-white">{name}</Text>
        </Space>
      ),
    },
    {
      title: "Cấp độ",
      dataIndex: "tier",
      key: "tier",
      render: (tier: string) => (
        <Tag color={tier === "CRITICAL" ? "volcano" : tier === "IMPORTANT" ? "blue" : "default"}>
          {tier || "SUPPORTING"}
        </Tag>
      ),
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      render: (status: string) => (
        <Tag
          icon={status === "UP" ? <CheckCircleOutlined /> : <CloseCircleOutlined />}
          color={status === "UP" ? "success" : "error"}
        >
          {status}
        </Tag>
      ),
    },
    {
      title: "Độ trễ (Latency)",
      dataIndex: "latencyMs",
      key: "latencyMs",
      render: (ms: number) => (
        <Text className={ms < 20 ? "!text-emerald-400" : ms < 100 ? "!text-amber-400" : "!text-rose-400"}>
          {ms} ms
        </Text>
      ),
    },
    {
      title: "Mô tả / Ghi chú",
      dataIndex: "details",
      key: "details",
      render: (details: string) => <Text className="!text-zinc-400 text-xs">{details}</Text>,
    },
  ];

  const serviceColumns = [
    {
      title: "Dịch vụ Microservice",
      dataIndex: "name",
      key: "name",
      render: (name: string) => (
        <Space orientation="horizontal">
          <CloudServerOutlined className="text-cyan-400" />
          <Text strong className="!text-white font-mono text-xs">{name}</Text>
        </Space>
      ),
    },
    {
      title: "Host : Cổng",
      key: "endpoint",
      render: (_: unknown, record: ServiceHealthItem) => (
        <Text className="!text-zinc-400 font-mono text-xs">{record.host}:{record.port}</Text>
      ),
    },
    {
      title: "Cấp độ",
      dataIndex: "tier",
      key: "tier",
      render: (tier: string) => (
        <Tag color={tier === "CRITICAL" ? "volcano" : tier === "IMPORTANT" ? "blue" : "default"}>
          {tier || "SUPPORTING"}
        </Tag>
      ),
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      render: (status: string) => (
        <Tag
          icon={status === "UP" ? <CheckCircleOutlined /> : <CloseCircleOutlined />}
          color={status === "UP" ? "success" : "default"}
        >
          {status}
        </Tag>
      ),
    },
    {
      title: "Phản hồi (Ping)",
      dataIndex: "latencyMs",
      key: "latencyMs",
      render: (ms: number, record: ServiceHealthItem) => {
        if (record.status !== "UP") return <Text className="!text-zinc-600">—</Text>;
        return (
          <Text className={ms < 50 ? "!text-emerald-400 font-mono" : "!text-amber-400 font-mono"}>
            {ms} ms
          </Text>
        );
      },
    },
  ];

  return (
    <div className="space-y-6">
      <div className="flex flex-col gap-2 sm:flex-row sm:items-center sm:justify-between">
        <div>
          <Title level={3} className="!mb-0 !text-white">
            Giám sát Sức khỏe Hạ tầng & Dịch vụ
          </Title>
          <Text className="!text-zinc-400">
            Trạng thái hoạt động thời gian thực của các Microservices, Cơ sở dữ liệu và tài nguyên máy chủ.
          </Text>
        </div>
        <Space>
          <div className="flexorientation-horizontal items-center gap-2 text-xs text-zinc-400">
            <span>Tự động quét (15s):</span>
            <Switch size="small" checked={autoRefresh} onChange={setAutoRefresh} />
          </div>
          <Button
            type="primary"
            icon={<ReloadOutlined />}
            loading={loading}
            onClick={() => fetchHealth()}
          >
            Quét lại
          </Button>
        </Space>
      </div>

      {loading && !health ? (
        <div className="flex h-64 items-center justify-center">
          <Spin size="large" tip="Đang kiểm tra kết nối các dịch vụ..." />
        </div>
      ) : (
        <>
          {health?.status === "DEGRADED" && (
            <Alert
              type="warning"
              showIcon
              icon={<ExclamationCircleOutlined />}
              message="Hệ thống đang hoạt động ở trạng thái suy giảm (Degraded)"
              description="Một số dịch vụ phụ hoặc kết nối cơ sở dữ liệu đang không phản hồi. Các luồng chính vẫn hoạt động bình thường."
            />
          )}

          {/* Metric Cards */}
          <Row gutter={[16, 16]}>
            <Col xs={24} sm={12} lg={6}>
              <Card className="!bg-[#12131a] !border-zinc-800">
                <div className="flex items-center justify-between">
                  <Text className="!text-zinc-400 text-xs">Trạng thái toàn cục</Text>
                  {health?.status === "HEALTHY" ? (
                    <Tag color="success" className="!font-semibold">HOẠT ĐỘNG TỐT</Tag>
                  ) : health?.status === "DEGRADED" ? (
                    <Tag color="warning" className="!font-semibold">SUY GIẢM</Tag>
                  ) : (
                    <Tag color="error" className="!font-semibold">GIÁN ĐOẠN</Tag>
                  )}
                </div>
                <div className="mt-3 flex items-baseline gap-2">
                  <span className="text-2xl font-bold text-white">
                    {health?.status || "UNKNOWN"}
                  </span>
                </div>
                <div className="mt-2 text-xs text-zinc-500">
                  Cập nhật: {lastUpdated.toLocaleTimeString()}
                </div>
              </Card>
            </Col>

            <Col xs={24} sm={12} lg={6}>
              <Card className="!bg-[#12131a] !border-zinc-800">
                <div className="flex items-center justify-between">
                  <Text className="!text-zinc-400 text-xs">Microservices sẵn sàng</Text>
                  <CloudServerOutlined className="text-cyan-400" />
                </div>
                <div className="mt-3 flex items-baseline gap-2">
                  <span className="text-2xl font-bold text-emerald-400">
                    {servicesUpCount}
                  </span>
                  <span className="text-zinc-500">/ {totalServices} online</span>
                </div>
                <div className="mt-2 text-xs text-zinc-500">
                  {servicesUpCount === totalServices ? "Tất cả node phản hồi" : `${totalServices - servicesUpCount} dịch vụ tắt/khởi động`}
                </div>
              </Card>
            </Col>

            <Col xs={24} sm={12} lg={6}>
              <Card className="!bg-[#12131a] !border-zinc-800">
                <div className="flex items-center justify-between">
                  <Text className="!text-zinc-400 text-xs">Cơ sở dữ liệu & Broker</Text>
                  <DatabaseOutlined className="text-blue-400" />
                </div>
                <div className="mt-3 flex items-baseline gap-2">
                  <span className="text-2xl font-bold text-blue-400">
                    {dbsUpCount}
                  </span>
                  <span className="text-zinc-500">/ {totalDbs} kết nối</span>
                </div>
                <div className="mt-2 text-xs text-zinc-500">
                  PostgreSQL · Redis · RabbitMQ · MongoDB
                </div>
              </Card>
            </Col>

            <Col xs={24} sm={12} lg={6}>
              <Card className="!bg-[#12131a] !border-zinc-800">
                <div className="flex items-center justify-between">
                  <Text className="!text-zinc-400 text-xs">Thời gian chạy (Uptime)</Text>
                  <FieldTimeOutlined className="text-amber-400" />
                </div>
                <div className="mt-3 flex items-baseline gap-2">
                  <span className="text-2xl font-bold text-amber-400">
                    {formatUptime(health?.uptimeSeconds || 0)}
                  </span>
                </div>
                <div className="mt-2 text-xs text-zinc-500">
                  Java {health?.jvm?.jvmVersion || "21"} · {health?.jvm?.availableProcessors || 4} CPU Cores
                </div>
              </Card>
            </Col>
          </Row>

          {/* JVM & Resources */}
          <Card
            className="!bg-[#12131a] !border-zinc-800"
            title={<span className="text-white text-sm font-semibold">Tài nguyên Bộ nhớ JVM (Identity & Admin Service)</span>}
          >
            <Row gutter={[24, 16]} align="middle">
              <Col xs={24} md={16}>
                <div className="mb-2 flex justify-between text-xs text-zinc-400">
                  <span>Heap Memory Đang Dùng</span>
                  <span>
                    <strong className="text-white">{health?.jvm?.heapUsedMb || 0} MB</strong> / {health?.jvm?.heapMaxMb || 0} MB ({heapPercent}%)
                  </span>
                </div>
                <Progress
                  percent={heapPercent}
                  strokeColor={heapPercent > 85 ? "#f43f5e" : heapPercent > 65 ? "#f59e0b" : "#10b981"}
                  trailColor="#27272a"
                />
              </Col>
              <Col xs={24} md={8}>
                <div className="rounded-lg bg-zinc-900/60 p-3 text-xs text-zinc-400 space-y-1">
                  <div>CPU khả dụng: <span className="text-white font-mono">{health?.jvm?.availableProcessors} Cores</span></div>
                  <div>Phiên bản máy ảo: <span className="text-white font-mono">{health?.jvm?.jvmVersion}</span></div>
                </div>
              </Col>
            </Row>
          </Card>

          {/* Databases Table */}
          <Card
            className="!bg-[#12131a] !border-zinc-800"
            title={<span className="text-white text-sm font-semibold">Trạng thái Cơ sở dữ liệu & Hàng đợi</span>}
          >
            <Table
              dataSource={health?.databases || []}
              columns={dbColumns}
              rowKey="name"
              pagination={false}
              size="small"
              className="ant-table-dark"
            />
          </Card>

          {/* Services Table */}
          <Card
            className="!bg-[#12131a] !border-zinc-800"
            title={<span className="text-white text-sm font-semibold">Lưới Giám sát 13 Microservices NexusHub</span>}
          >
            <Table
              dataSource={health?.services || []}
              columns={serviceColumns}
              rowKey="name"
              pagination={false}
              size="small"
              className="ant-table-dark"
            />
          </Card>
        </>
      )}
    </div>
  );
}

