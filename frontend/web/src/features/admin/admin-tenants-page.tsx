"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Input, Select, Table } from "antd";
import type { TableProps } from "antd";
import { ArrowRight, Check, Copy, RefreshCw, RotateCcw, Search } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminTenantResponse,
  type AdminTenantStatsResponse,
  type TenantMode,
  type TenantStatus,
} from "@/services/admin-tenant.service";

const PAGE_SIZE = 20;

const STATUS_OPTIONS: { label: string; value: TenantStatus }[] = [
  { label: "Đang hoạt động", value: "ACTIVE" },
  { label: "Đã khoá", value: "SUSPENDED" },
  { label: "Hết hạn dùng thử", value: "TRIAL_EXPIRED" },
  { label: "Đang chờ xoá", value: "DELETING" },
  { label: "Đã xoá", value: "DELETED" },
];

const STATUS_META: Record<TenantStatus, { label: string; dot: string; text: string }> = {
  ACTIVE: { label: "Đang hoạt động", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  SUSPENDED: { label: "Đã khoá", dot: "bg-rose-400", text: "text-rose-300" },
  TRIAL_EXPIRED: { label: "Hết hạn dùng thử", dot: "bg-amber-400", text: "text-amber-200" },
  DELETING: { label: "Đang chờ xoá", dot: "bg-orange-400", text: "text-orange-300" },
  DELETED: { label: "Đã xoá", dot: "bg-[#6B7280]", text: "text-[#6B7280]" },
};

const MODE_META: Record<TenantMode, { label: string; badgeClass: string }> = {
  RAG_MODE: {
    label: "RAG AI",
    badgeClass: "border-white/[0.1] bg-white/[0.04] text-[#D1D7E0]",
  },
  WEBHOOK_MODE: {
    label: "Webhook",
    badgeClass: "border-sky-400/25 bg-sky-500/10 text-sky-300",
  },
};

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

function formatDate(value: string | null): string {
  if (!value) return "Chưa ghi nhận";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

export function AdminTenantsPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [query, setQuery] = useState(() => searchParams.get("query") ?? "");
  const [searchInput, setSearchInput] = useState(query);
  const [status, setStatus] = useState<TenantStatus | undefined>(
    () => (searchParams.get("status") as TenantStatus | null) ?? undefined,
  );
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [data, setData] = useState<AdminTenantResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [stats, setStats] = useState<AdminTenantStatsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  useEffect(() => {
    const handle = setTimeout(() => {
      const trimmed = searchInput.trim();
      setQuery((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 350);
    return () => clearTimeout(handle);
  }, [searchInput]);

  useEffect(() => {
    const params = new URLSearchParams();
    if (query) params.set("query", query);
    if (status) params.set("status", status);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [query, status, page, pathname, router]);

  const loadTenants = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const [result, nextStats] = await Promise.all([
        adminTenantService.search({
          query: query || undefined,
          status,
          page,
          size: PAGE_SIZE,
        }),
        adminTenantService.getStats().catch(() => null),
      ]);
      setData(result.content);
      setTotal(result.totalElements);
      if (nextStats) setStats(nextStats);
    } catch (err) {
      const message = err instanceof ApiError ? err.message : "Không tải được danh sách tenant";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, status, page]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadTenants(), 0);
    return () => window.clearTimeout(timer);
  }, [loadTenants]);

  const handleCopy = (e: React.MouseEvent, key: string, text: string, label: string) => {
    e.stopPropagation();
    void navigator.clipboard.writeText(text);
    setCopiedKey(key);
    toast.success(`Đã sao chép ${label}`);
    window.setTimeout(() => {
      setCopiedKey((prev) => (prev === key ? null : prev));
    }, 1500);
  };

  const resetFilters = () => {
    setSearchInput("");
    setQuery("");
    setStatus(undefined);
    setPage(0);
  };

  const applyStatusFilter = (nextStatus?: TenantStatus) => {
    setSearchInput("");
    setQuery("");
    setStatus(nextStatus);
    setPage(0);
  };

  const hasActiveFilters = Boolean(query || status);

  const activeCount = stats?.byStatus.ACTIVE ?? 0;
  const suspendedCount = stats?.byStatus.SUSPENDED ?? 0;
  const deletingCount = stats?.byStatus.DELETING ?? 0;
  const trialExpiredCount = stats?.byStatus.TRIAL_EXPIRED ?? 0;

  const columns: TableProps<AdminTenantResponse>["columns"] = [
    {
      title: "Workspace",
      key: "workspace",
      render: (_: unknown, record) => (
        <div className="min-w-0">
          <div className="truncate text-sm font-medium text-[#F5F6F8]">{record.name}</div>
          <div className="mt-0.5 flex items-center gap-1.5 text-xs text-[#6B7280]">
            <span className="truncate font-mono">{record.slug}</span>
            <button
              type="button"
              title="Sao chép slug"
              onClick={(e) => handleCopy(e, `slug-${record.id}`, record.slug, "slug")}
              className="shrink-0 rounded p-0.5 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
            >
              {copiedKey === `slug-${record.id}` ? (
                <Check className="h-3 w-3 text-emerald-400" />
              ) : (
                <Copy className="h-3 w-3" />
              )}
            </button>
          </div>
        </div>
      ),
    },
    {
      title: "App ID",
      dataIndex: "appId",
      key: "appId",
      className: "whitespace-nowrap",
      render: (appId: string | null, record) =>
        appId ? (
          <div className="inline-flex items-center gap-1.5">
            <span className="rounded border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 font-mono text-xs text-[#D1D7E0]">
              {appId}
            </span>
            <button
              type="button"
              title="Sao chép App ID"
              onClick={(e) => handleCopy(e, `app-${record.id}`, appId, "App ID")}
              className="rounded p-0.5 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0]"
            >
              {copiedKey === `app-${record.id}` ? (
                <Check className="h-3 w-3 text-emerald-400" />
              ) : (
                <Copy className="h-3 w-3" />
              )}
            </button>
          </div>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "Chế độ",
      dataIndex: "activeMode",
      key: "activeMode",
      className: "whitespace-nowrap",
      render: (mode: TenantMode) => {
        const meta = MODE_META[mode] ?? {
          label: mode,
          badgeClass: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
        };
        return (
          <span
            className={`inline-flex items-center rounded-md border px-2 py-0.5 text-xs font-medium ${meta.badgeClass}`}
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
      render: (s: TenantStatus) => {
        const meta = STATUS_META[s];
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Ngày tạo",
      dataIndex: "createdAt",
      key: "createdAt",
      className: "whitespace-nowrap",
      render: (createdAt: string | null) => (
        <span className={`text-xs ${createdAt ? "text-[#9BA3B2]" : "text-[#6B7280]"}`}>
          {formatDate(createdAt)}
        </span>
      ),
    },
    {
      title: "",
      key: "action",
      width: 96,
      align: "right",
      className: "whitespace-nowrap",
      render: () => (
        <span className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition group-hover:text-[#F5F6F8]">
          Chi tiết
          <ArrowRight className="h-3.5 w-3.5" />
        </span>
      ),
    },
  ];

  return (
    <div className="flex flex-col gap-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">Tenant</h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Quản lý không gian làm việc, hạn mức sử dụng và trạng thái hoạt động · Tổng{" "}
            <span className="font-medium text-[#E5E7EB]">
              {(stats?.total ?? total).toLocaleString("vi-VN")}
            </span>{" "}
            workspace
          </p>
        </div>
        <button
          type="button"
          onClick={() => void loadTenants()}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          Làm mới
        </button>
      </div>

      {/* KPI Summary Cards */}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <button
          type="button"
          onClick={() => applyStatusFilter(undefined)}
          className={`rounded-xl border p-4 text-left transition ${
            !status && !query
              ? "border-white/[0.22] bg-[#161922]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Tổng workspace</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-[#F5F6F8]">
            {(stats?.total ?? total).toLocaleString("vi-VN")}
          </div>
        </button>

        <button
          type="button"
          onClick={() => applyStatusFilter(status === "ACTIVE" ? undefined : "ACTIVE")}
          className={`rounded-xl border p-4 text-left transition ${
            status === "ACTIVE"
              ? "border-emerald-500/40 bg-emerald-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Đang hoạt động</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-emerald-400">
            {activeCount.toLocaleString("vi-VN")}
          </div>
        </button>

        <button
          type="button"
          onClick={() => applyStatusFilter(status === "SUSPENDED" ? undefined : "SUSPENDED")}
          className={`rounded-xl border p-4 text-left transition ${
            status === "SUSPENDED"
              ? "border-rose-500/40 bg-rose-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Đã khoá</div>
          <div
            className={`mt-1.5 text-2xl font-semibold tabular-nums ${
              suspendedCount > 0 ? "text-rose-400" : "text-[#F5F6F8]"
            }`}
          >
            {suspendedCount.toLocaleString("vi-VN")}
          </div>
        </button>

        <button
          type="button"
          onClick={() => applyStatusFilter(status === "DELETING" ? undefined : "DELETING")}
          className={`rounded-xl border p-4 text-left transition ${
            status === "DELETING"
              ? "border-amber-500/40 bg-amber-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Chờ xoá / Hết hạn</div>
          <div className="mt-1.5 flex items-baseline gap-2 text-lg font-semibold tabular-nums text-[#F5F6F8]">
            <span className={deletingCount > 0 ? "text-amber-300" : ""}>
              {deletingCount} chờ xoá
            </span>
            <span className="text-xs font-normal text-[#6B7280]">·</span>
            <span className="text-sm font-medium text-[#9BA3B2]">
              {trialExpiredCount} hết hạn
            </span>
          </div>
        </button>
      </div>

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-[#111318] p-3.5">
        <div className="flex flex-1 flex-wrap items-center gap-2.5">
          <Input
            prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
            placeholder="Tìm theo tên hoặc slug..."
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            className="w-full sm:!w-72"
          />
          <Select
            placeholder="Tất cả trạng thái"
            allowClear
            value={status}
            onChange={(value) => {
              setStatus(value);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
            className="w-full sm:!w-52"
          />
        </div>

        {hasActiveFilters && (
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05]"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Xoá bộ lọc
          </button>
        )}
      </div>

      {loadError ? (
        <Alert
          type="error"
          title="Không tải được danh sách tenant"
          description={loadError}
          showIcon
          action={
            <button
              type="button"
              onClick={() => void loadTenants()}
              className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
            >
              Thử lại
            </button>
          }
        />
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <Table<AdminTenantResponse>
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={data}
            scroll={{ x: "max-content" }}
            locale={{ emptyText: "Không có workspace nào khớp bộ lọc" }}
            onRow={(record) => ({
              onClick: () => router.push(`/admin/tenants/${record.id}`),
              className: "group cursor-pointer",
            })}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              total,
              showSizeChanger: false,
              showTotal: (t, range) => (
                <span className="text-xs text-[#6B7280]">
                  Hiển thị {range[0]}–{range[1]} / {t} workspace
                </span>
              ),
              onChange: (newPage) => setPage(newPage - 1),
            }}
          />
        </div>
      )}
    </div>
  );
}
