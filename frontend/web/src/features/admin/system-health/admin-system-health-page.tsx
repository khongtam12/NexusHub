"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Input, Skeleton, Switch, Table } from "antd";
import type { TableProps } from "antd";
import { RefreshCw, Search } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminSystemHealthService,
  type DatabaseHealthItem,
  type ServiceHealthItem,
  type SystemHealthResponse,
} from "@/services/admin-system-health.service";

type ServiceFilter = "ALL" | "CRITICAL" | "ISSUES";

const GLOBAL_STATUS_META: Record<
  SystemHealthResponse["status"],
  { label: string; dot: string; badge: string; text: string }
> = {
  HEALTHY: {
    label: "Hoạt động tốt",
    dot: "bg-emerald-400",
    badge: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
    text: "text-emerald-400",
  },
  DEGRADED: {
    label: "Suy giảm",
    dot: "bg-amber-400",
    badge: "border-amber-500/30 bg-amber-500/10 text-amber-200",
    text: "text-amber-300",
  },
  DOWN: {
    label: "Gián đoạn",
    dot: "bg-rose-400",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
    text: "text-rose-400",
  },
};

const TIER_META: Record<string, { label: string; badge: string }> = {
  CRITICAL: {
    label: "Trọng yếu",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
  IMPORTANT: {
    label: "Quan trọng",
    badge: "border-sky-400/25 bg-sky-500/10 text-sky-300",
  },
  SUPPORTING: {
    label: "Hỗ trợ",
    badge: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
  },
};

const ITEM_STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  UP: { label: "Đang hoạt động", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DEGRADED: { label: "Suy giảm", dot: "bg-amber-400", text: "text-amber-200" },
  DOWN: { label: "Ngừng phản hồi", dot: "bg-rose-400", text: "text-rose-300" },
};

function formatUptime(seconds: number): string {
  const d = Math.floor(seconds / 86400);
  const h = Math.floor((seconds % 86400) / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  const s = seconds % 60;
  if (d > 0) return `${d}d ${h}h ${m}m`;
  if (h > 0) return `${h}h ${m}m`;
  return `${m}m ${s}s`;
}

function statusSortRank(status: string): number {
  if (status === "DOWN") return 0;
  if (status === "DEGRADED") return 1;
  return 2;
}

export function AdminSystemHealthPage() {
  const [health, setHealth] = useState<SystemHealthResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [autoRefresh, setAutoRefresh] = useState(false);
  const [lastUpdated, setLastUpdated] = useState<string | null>(null);

  const [serviceQuery, setServiceQuery] = useState("");
  const [serviceFilter, setServiceFilter] = useState<ServiceFilter>("ALL");

  const fetchHealth = useCallback(async (isSilent = false) => {
    try {
      if (isSilent) {
        setRefreshing(true);
      } else {
        setLoading(true);
      }
      setLoadError(null);
      const data = await adminSystemHealthService.getSystemHealth();
      setHealth(data);
      setLastUpdated(new Date().toLocaleTimeString("vi-VN", { hour12: false }));
    } catch (err) {
      const message =
        err instanceof ApiError ? err.message : "Không thể kiểm tra sức khoẻ hệ thống";
      setLoadError(message);
      if (!isSilent) {
        toast.error(message);
      }
    } finally {
      setLoading(false);
      setRefreshing(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => void fetchHealth(false), 0);
    return () => window.clearTimeout(timer);
  }, [fetchHealth]);

  useEffect(() => {
    if (!autoRefresh) return;
    const interval = window.setInterval(() => {
      void fetchHealth(true);
    }, 15000);
    return () => window.clearInterval(interval);
  }, [autoRefresh, fetchHealth]);

  const sortedDatabases = useMemo(() => {
    return [...(health?.databases ?? [])].sort(
      (a, b) => statusSortRank(a.status) - statusSortRank(b.status),
    );
  }, [health]);

  const filteredServices = useMemo(() => {
    const q = serviceQuery.trim().toLowerCase();
    return [...(health?.services ?? [])]
      .filter((s) => {
        if (serviceFilter === "CRITICAL" && s.tier !== "CRITICAL") return false;
        if (serviceFilter === "ISSUES" && s.status === "UP") return false;
        if (q && !s.name.toLowerCase().includes(q) && !`${s.host}:${s.port}`.toLowerCase().includes(q)) {
          return false;
        }
        return true;
      })
      .sort((a, b) => statusSortRank(a.status) - statusSortRank(b.status));
  }, [health, serviceQuery, serviceFilter]);

  const servicesUpCount = health?.services.filter((s) => s.status === "UP").length ?? 0;
  const totalServices = health?.services.length ?? 0;
  const serviceIssueCount = totalServices - servicesUpCount;
  const dbsUpCount = health?.databases.filter((d) => d.status === "UP").length ?? 0;
  const totalDbs = health?.databases.length ?? 0;

  const avgServiceLatency = useMemo(() => {
    const up = (health?.services ?? []).filter((s) => s.status === "UP");
    if (!up.length) return null;
    const total = up.reduce((acc, s) => acc + s.latencyMs, 0);
    return Math.round(total / up.length);
  }, [health]);

  const heapPercent = health?.jvm.heapMaxMb
    ? Math.min(100, Math.round((health.jvm.heapUsedMb / health.jvm.heapMaxMb) * 100))
    : 0;

  const globalStatusMeta = health ? GLOBAL_STATUS_META[health.status] : null;

  const dbColumns: TableProps<DatabaseHealthItem>["columns"] = [
    {
      title: "Hạ tầng / Lưu trữ",
      dataIndex: "name",
      key: "name",
      className: "whitespace-nowrap",
      render: (name: string) => <span className="text-sm font-medium text-[#F5F6F8]">{name}</span>,
    },
    {
      title: "Cấp độ",
      dataIndex: "tier",
      key: "tier",
      className: "whitespace-nowrap",
      render: (tier?: string) => {
        const meta = TIER_META[tier ?? "SUPPORTING"] ?? TIER_META.SUPPORTING;
        return (
          <span
            className={`inline-flex items-center rounded-md border px-2 py-0.5 text-xs font-medium ${meta.badge}`}
          >
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      render: (status: string) => {
        const meta = ITEM_STATUS_META[status] ?? ITEM_STATUS_META.DOWN;
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Độ trễ",
      dataIndex: "latencyMs",
      key: "latencyMs",
      className: "whitespace-nowrap",
      render: (ms: number, record) =>
        record.status === "UP" ? (
          <span
            className={`font-mono text-xs tabular-nums ${
              ms < 25 ? "text-emerald-400" : ms < 100 ? "text-amber-300" : "text-rose-400"
            }`}
          >
            {ms} ms
          </span>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "Mô tả",
      dataIndex: "details",
      key: "details",
      render: (details: string) => <span className="text-xs text-[#9BA3B2]">{details || "—"}</span>,
    },
  ];

  const serviceColumns: TableProps<ServiceHealthItem>["columns"] = [
    {
      title: "Dịch vụ",
      dataIndex: "name",
      key: "name",
      className: "whitespace-nowrap",
      render: (name: string) => (
        <span className="font-mono text-xs font-medium text-[#F5F6F8]">{name}</span>
      ),
    },
    {
      title: "Địa chỉ nội bộ",
      key: "endpoint",
      className: "whitespace-nowrap",
      render: (_: unknown, record) => (
        <span className="font-mono text-xs text-[#6B7280]">
          {record.host}:{record.port}
        </span>
      ),
    },
    {
      title: "Cấp độ",
      dataIndex: "tier",
      key: "tier",
      className: "whitespace-nowrap",
      render: (tier?: string) => {
        const meta = TIER_META[tier ?? "SUPPORTING"] ?? TIER_META.SUPPORTING;
        return (
          <span
            className={`inline-flex items-center rounded-md border px-2 py-0.5 text-xs font-medium ${meta.badge}`}
          >
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Trạng thái",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      render: (status: string) => {
        const meta = ITEM_STATUS_META[status] ?? ITEM_STATUS_META.DOWN;
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Phản hồi",
      dataIndex: "latencyMs",
      key: "latencyMs",
      align: "right",
      className: "whitespace-nowrap",
      render: (ms: number, record) =>
        record.status === "UP" ? (
          <span
            className={`font-mono text-xs tabular-nums ${
              ms < 50 ? "text-emerald-400" : ms < 150 ? "text-amber-300" : "text-rose-400"
            }`}
          >
            {ms} ms
          </span>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
  ];

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">Sức khoẻ hệ thống</h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Giám sát trạng thái hoạt động của các microservices, cơ sở dữ liệu và tài nguyên máy chủ
            {lastUpdated ? ` · Cập nhật lúc ${lastUpdated}` : ""}
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-3">
          <label className="inline-flex cursor-pointer items-center gap-2 rounded-lg border border-white/[0.08] bg-[#111318] px-3 py-1.5 text-xs text-[#9BA3B2]">
            <span>Tự động quét (15s)</span>
            <Switch size="small" checked={autoRefresh} onChange={setAutoRefresh} />
          </label>

          <button
            type="button"
            onClick={() => void fetchHealth(Boolean(health))}
            disabled={loading || refreshing}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading || refreshing ? "animate-spin" : ""}`} />
            Quét lại
          </button>
        </div>
      </div>

      {/* Load Error */}
      {loadError && (
        <Alert
          type="error"
          showIcon
          title="Không thể cập nhật trạng thái hệ thống"
          description={loadError}
          action={
            <button
              type="button"
              onClick={() => void fetchHealth(false)}
              className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
            >
              Thử lại
            </button>
          }
        />
      )}

      {loading && !health ? (
        <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-6">
          <Skeleton active paragraph={{ rows: 8 }} />
        </div>
      ) : (
        health && (
          <>
            {health.status === "DEGRADED" && (
              <Alert
                type="warning"
                showIcon
                title="Hệ thống đang hoạt động ở trạng thái suy giảm"
                description="Một số dịch vụ hỗ trợ hoặc kết nối lưu trữ hiện chưa phản hồi. Các luồng chính vẫn đang hoạt động."
              />
            )}

            {health.status === "DOWN" && (
              <Alert
                type="error"
                showIcon
                title="Hệ thống đang bị gián đoạn"
                description="Một hoặc nhiều thành phần trọng yếu đang ngừng phản hồi. Cần kiểm tra ngay các mục được đánh dấu đỏ bên dưới."
              />
            )}

            {/* 4 KPI Cards */}
            <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs text-[#9BA3B2]">Trạng thái toàn cục</span>
                  {globalStatusMeta && (
                    <span
                      className={`inline-flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-[11px] font-medium ${globalStatusMeta.badge}`}
                    >
                      <span className={`h-1.5 w-1.5 rounded-full ${globalStatusMeta.dot}`} />
                      {globalStatusMeta.label}
                    </span>
                  )}
                </div>
                <div
                  className={`mt-2 text-2xl font-semibold ${globalStatusMeta?.text ?? "text-[#F5F6F8]"}`}
                >
                  {globalStatusMeta?.label ?? "—"}
                </div>
                <div className="mt-1.5 text-[11px] text-[#6B7280]">
                  {lastUpdated ? `Quét gần nhất: ${lastUpdated}` : "—"}
                </div>
              </div>

              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="text-xs text-[#9BA3B2]">Microservices sẵn sàng</div>
                <div className="mt-2 flex items-baseline gap-1.5 tabular-nums">
                  <span
                    className={`text-2xl font-semibold ${
                      serviceIssueCount > 0 ? "text-amber-300" : "text-emerald-400"
                    }`}
                  >
                    {servicesUpCount}
                  </span>
                  <span className="text-xs text-[#6B7280]">/ {totalServices} đang hoạt động</span>
                </div>
                <div className="mt-1.5 text-[11px] text-[#6B7280]">
                  {serviceIssueCount === 0
                    ? "Tất cả dịch vụ đều phản hồi"
                    : `${serviceIssueCount} dịch vụ đang gặp sự cố`}
                </div>
              </div>

              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="text-xs text-[#9BA3B2]">Cơ sở dữ liệu &amp; Hàng đợi</div>
                <div className="mt-2 flex items-baseline gap-1.5 tabular-nums">
                  <span
                    className={`text-2xl font-semibold ${
                      dbsUpCount < totalDbs ? "text-rose-400" : "text-[#F5F6F8]"
                    }`}
                  >
                    {dbsUpCount}
                  </span>
                  <span className="text-xs text-[#6B7280]">/ {totalDbs} kết nối</span>
                </div>
                <div className="mt-1.5 truncate text-[11px] text-[#6B7280]">
                  PostgreSQL · Redis · RabbitMQ · MongoDB
                </div>
              </div>

              <div className="rounded-xl border border-white/[0.08] bg-[#111318] p-4">
                <div className="text-xs text-[#9BA3B2]">Thời gian chạy (Uptime)</div>
                <div className="mt-2 text-2xl font-semibold tabular-nums text-[#F5F6F8]">
                  {formatUptime(health.uptimeSeconds)}
                </div>
                <div className="mt-1.5 text-[11px] text-[#6B7280]">
                  Java {health.jvm.jvmVersion} · {health.jvm.availableProcessors} CPU Cores
                </div>
              </div>
            </div>

            {/* JVM Resources */}
            <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="text-sm font-semibold text-[#F5F6F8]">
                    Tài nguyên bộ nhớ JVM (Identity &amp; Admin)
                  </h2>
                  <p className="mt-0.5 text-xs text-[#6B7280]">
                    Heap đang dùng:{" "}
                    <span className="font-medium text-[#D1D7E0]">
                      {health.jvm.heapUsedMb.toLocaleString("vi-VN")} MB
                    </span>{" "}
                    / {health.jvm.heapMaxMb.toLocaleString("vi-VN")} MB ({heapPercent}%)
                  </p>
                </div>

                <div className="flex flex-wrap items-center gap-4 text-xs text-[#9BA3B2]">
                  <span>
                    CPU: <strong className="font-mono text-[#E5E7EB]">{health.jvm.availableProcessors} Cores</strong>
                  </span>
                  <span>
                    JVM: <strong className="font-mono text-[#E5E7EB]">{health.jvm.jvmVersion}</strong>
                  </span>
                </div>
              </div>

              <div className="mt-3.5 h-2 w-full overflow-hidden rounded-full bg-white/[0.07]">
                <div
                  className={`h-full rounded-full transition-all ${
                    heapPercent >= 85
                      ? "bg-rose-400"
                      : heapPercent >= 65
                        ? "bg-amber-400"
                        : "bg-emerald-400"
                  }`}
                  style={{ width: `${heapPercent}%` }}
                />
              </div>
            </section>

            {/* Databases & Broker Table */}
            <section className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
              <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-3.5">
                <div className="flex items-center gap-2">
                  <h2 className="text-sm font-semibold text-[#F5F6F8]">
                    Cơ sở dữ liệu &amp; Hàng đợi
                  </h2>
                  <span className="rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs text-[#9BA3B2]">
                    {dbsUpCount}/{totalDbs}
                  </span>
                </div>
              </div>
              <Table<DatabaseHealthItem>
                rowKey="name"
                size="small"
                pagination={false}
                scroll={{ x: "max-content" }}
                columns={dbColumns}
                dataSource={sortedDatabases}
                rowClassName={(record) => (record.status !== "UP" ? "bg-rose-500/[0.05]" : "")}
              />
            </section>

            {/* Microservices Table */}
            <section className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
              <div className="flex flex-wrap items-center justify-between gap-3 border-b border-white/[0.06] px-5 py-3.5">
                <div className="flex flex-wrap items-center gap-2.5">
                  <h2 className="text-sm font-semibold text-[#F5F6F8]">
                    Danh sách Microservices ({totalServices})
                  </h2>
                  {avgServiceLatency != null && (
                    <span className="text-xs text-[#6B7280]">
                      Phản hồi TB: <span className="font-mono text-[#9BA3B2]">{avgServiceLatency} ms</span>
                    </span>
                  )}
                </div>

                <div className="flex flex-wrap items-center gap-2">
                  <div className="inline-flex rounded-lg border border-white/[0.08] bg-[#0B0D12] p-0.5 text-xs">
                    {(
                      [
                        { id: "ALL", label: "Tất cả" },
                        { id: "CRITICAL", label: "Trọng yếu" },
                        { id: "ISSUES", label: `Đang lỗi (${serviceIssueCount})` },
                      ] as const
                    ).map((tab) => (
                      <button
                        key={tab.id}
                        type="button"
                        onClick={() => setServiceFilter(tab.id)}
                        className={`rounded-md px-2.5 py-1 font-medium transition ${
                          serviceFilter === tab.id
                            ? "bg-[#1C202B] text-[#F5F6F8]"
                            : "text-[#9BA3B2] hover:text-[#D1D7E0]"
                        }`}
                      >
                        {tab.label}
                      </button>
                    ))}
                  </div>

                  <Input
                    prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
                    placeholder="Lọc theo tên dịch vụ..."
                    value={serviceQuery}
                    onChange={(e) => setServiceQuery(e.target.value)}
                    allowClear
                    className="w-full sm:!w-52"
                  />
                </div>
              </div>

              <Table<ServiceHealthItem>
                rowKey="name"
                size="small"
                pagination={false}
                scroll={{ x: "max-content" }}
                columns={serviceColumns}
                dataSource={filteredServices}
                locale={{ emptyText: "Không có dịch vụ nào khớp bộ lọc" }}
                rowClassName={(record) => (record.status !== "UP" ? "bg-rose-500/[0.05]" : "")}
              />
            </section>
          </>
        )
      )}
    </div>
  );
}
