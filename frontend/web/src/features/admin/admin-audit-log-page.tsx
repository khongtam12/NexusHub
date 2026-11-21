"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, DatePicker, Input, Select, Table } from "antd";
import type { TableProps } from "antd";
import dayjs, { type Dayjs } from "dayjs";
import { ArrowRight, Download, RefreshCw, RotateCcw, Search } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditAction,
  type AdminAuditLogResponse,
  type AdminAuditOutcome,
  type AdminUserResponse,
} from "@/services/admin.service";
import { AuditLogDetailDrawer } from "./components/audit-log-detail-drawer";

const { RangePicker } = DatePicker;

const PAGE_SIZE = 20;

const ACTION_OPTIONS: { label: string; value: AdminAuditAction }[] = [
  { label: "Tạo admin đầu tiên (bootstrap)", value: "BOOTSTRAP_SUPER_ADMIN" },
  { label: "Tạo tài khoản vận hành", value: "CREATE_ADMIN_ACCOUNT" },
  { label: "Đổi vai trò hệ thống", value: "CHANGE_SYSTEM_ROLE" },
  { label: "Khoá tài khoản", value: "SUSPEND_USER" },
  { label: "Mở khoá tài khoản", value: "ACTIVATE_USER" },
  { label: "Buộc đăng xuất", value: "FORCE_LOGOUT" },
  { label: "Gửi mã đặt lại mật khẩu", value: "SEND_PASSWORD_RESET" },
  { label: "Truy cập admin bị từ chối", value: "ADMIN_ACCESS_DENIED" },
  { label: "Khoá tenant", value: "SUSPEND_TENANT" },
  { label: "Mở khoá tenant", value: "ACTIVATE_TENANT" },
  { label: "Xoá tenant", value: "DELETE_TENANT" },
  { label: "Khôi phục tenant", value: "RESTORE_TENANT" },
  { label: "Cập nhật chế độ / quota tenant", value: "UPDATE_TENANT_QUOTA" },
  { label: "Cập nhật gói dịch vụ", value: "UPDATE_SUBSCRIPTION_PLAN" },
  { label: "Lưu thông báo hệ thống", value: "UPSERT_SYSTEM_ANNOUNCEMENT" },
  { label: "Xoá thông báo hệ thống", value: "DELETE_SYSTEM_ANNOUNCEMENT" },
];

export const ACTION_LABEL: Record<AdminAuditAction, string> = Object.fromEntries(
  ACTION_OPTIONS.map((o) => [o.value, o.label]),
) as Record<AdminAuditAction, string>;

export const OUTCOME_LABEL: Record<AdminAuditOutcome, string> = {
  SUCCESS: "Thành công",
  DENIED: "Bị từ chối",
  FAILED: "Thất bại",
};

const OUTCOME_META: Record<AdminAuditOutcome, { label: string; dot: string; text: string }> = {
  SUCCESS: { label: "Thành công", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DENIED: { label: "Bị từ chối", dot: "bg-amber-400", text: "text-amber-200" },
  FAILED: { label: "Thất bại", dot: "bg-rose-400", text: "text-rose-300" },
};

const TARGET_TYPE_LABEL: Record<string, string> = {
  USER: "Người dùng",
  TENANT: "Workspace",
  PLAN: "Gói dịch vụ",
  ANNOUNCEMENT: "Thông báo",
  ENDPOINT: "Endpoint",
};

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

function formatDate(value: string): string {
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

function shortenTargetId(targetType: string | null, targetId: string | null): string {
  if (!targetId) return "";
  if (targetType === "ENDPOINT") return targetId;
  if (targetId.length > 14) return `${targetId.slice(0, 8)}...${targetId.slice(-4)}`;
  return targetId;
}

export function AdminAuditLogPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();

  const [query, setQuery] = useState(() => searchParams.get("query") ?? "");
  const [searchInput, setSearchInput] = useState(query);
  const [actorUserId, setActorUserId] = useState<string | undefined>(
    () => searchParams.get("actorUserId") ?? undefined,
  );
  const [action, setAction] = useState<AdminAuditAction | undefined>(
    () => (searchParams.get("action") as AdminAuditAction | null) ?? undefined,
  );
  const [dateRange, setDateRange] = useState<[Dayjs, Dayjs] | null>(() => {
    const f = searchParams.get("from");
    const t = searchParams.get("to");
    return f && t ? [dayjs(f), dayjs(t)] : null;
  });
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [adminActors, setAdminActors] = useState<AdminUserResponse[]>([]);
  const [data, setData] = useState<AdminAuditLogResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [selectedLog, setSelectedLog] = useState<AdminAuditLogResponse | null>(null);

  const from = dateRange?.[0].startOf("day").toISOString();
  const to = dateRange?.[1].endOf("day").toISOString();

  // Load admin accounts for friendly email-based actor filter
  useEffect(() => {
    let cancelled = false;
    Promise.all([
      adminService.listUsers({ systemRole: "SUPER_ADMIN", size: 50 }).catch(() => null),
      adminService.listUsers({ systemRole: "SUPPORT_ADMIN", size: 50 }).catch(() => null),
    ]).then(([superAdmins, supportAdmins]) => {
      if (cancelled) return;
      const merged = [
        ...(superAdmins?.content ?? []),
        ...(supportAdmins?.content ?? []),
      ].sort((a, b) => a.email.localeCompare(b.email));
      setAdminActors(merged);
    });
    return () => {
      cancelled = true;
    };
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = searchInput.trim();
      setQuery((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 350);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  useEffect(() => {
    const params = new URLSearchParams();
    if (query) params.set("query", query);
    if (actorUserId) params.set("actorUserId", actorUserId);
    if (action) params.set("action", action);
    if (from) params.set("from", from);
    if (to) params.set("to", to);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [query, actorUserId, action, from, to, page, pathname, router]);

  const loadLogs = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const result = await adminService.listAuditLogs({
        query: query || undefined,
        actorUserId: actorUserId || undefined,
        action,
        from,
        to,
        page,
        size: PAGE_SIZE,
      });
      setData(result.content);
      setTotal(result.totalElements);
    } catch (err) {
      const message = err instanceof ApiError ? err.message : "Không tải được nhật ký quản trị";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, actorUserId, action, from, to, page]);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      void loadLogs();
    }, 0);
    return () => window.clearTimeout(timer);
  }, [loadLogs]);

  const exportToCsv = () => {
    if (!data.length) return;
    const headers = [
      "ID",
      "CreatedAt",
      "ActorEmail",
      "ActorRole",
      "Action",
      "TargetType",
      "TargetId",
      "ValueBefore",
      "ValueAfter",
      "Reason",
      "Outcome",
      "IPAddress",
    ];
    const escapeCsv = (val: string | null | undefined) =>
      `"${(val ?? "").replace(/"/g, '""')}"`;

    const rows = data.map((l) => [
      escapeCsv(l.id),
      escapeCsv(l.createdAt),
      escapeCsv(l.actorEmail),
      escapeCsv(l.actorRole),
      escapeCsv(l.action),
      escapeCsv(l.targetType),
      escapeCsv(l.targetId),
      escapeCsv(l.valueBefore),
      escapeCsv(l.valueAfter),
      escapeCsv(l.reason),
      escapeCsv(l.outcome),
      escapeCsv(l.ipAddress),
    ]);

    const csvText = "\uFEFF" + [headers.join(","), ...rows.map((r) => r.join(","))].join("\n");
    const blob = new Blob([csvText], { type: "text/csv;charset=utf-8;" });
    const url = URL.createObjectURL(blob);
    const link = document.createElement("a");
    link.href = url;
    link.download = `audit-logs-${dayjs().format("YYYYMMDD-HHmmss")}.csv`;
    document.body.appendChild(link);
    link.click();
    document.body.removeChild(link);
    URL.revokeObjectURL(url);
  };

  const resetFilters = () => {
    setSearchInput("");
    setQuery("");
    setActorUserId(undefined);
    setAction(undefined);
    setDateRange(null);
    setPage(0);
  };

  const hasFilters = Boolean(query || actorUserId || action || dateRange);

  const actorOptions = adminActors.map((u) => ({
    value: u.id,
    label: `${u.email} (${u.systemRole === "SUPER_ADMIN" ? "Super Admin" : "Support Admin"})`,
  }));

  const columns: TableProps<AdminAuditLogResponse>["columns"] = [
    {
      title: "Thời điểm",
      dataIndex: "createdAt",
      key: "createdAt",
      className: "whitespace-nowrap",
      width: 168,
      render: (createdAt: string) => (
        <span className="text-xs tabular-nums text-[#9BA3B2]">{formatDate(createdAt)}</span>
      ),
    },
    {
      title: "Người thực hiện",
      key: "actor",
      className: "whitespace-nowrap",
      render: (_, record) => (
        <div className="flex flex-col gap-0.5">
          <span className="text-xs font-medium text-[#F5F6F8]">
            {record.actorEmail || (
              <span className="font-normal text-[#6B7280]">Ẩn danh (chưa xác thực)</span>
            )}
          </span>
          {record.actorRole && (
            <span className="text-[10px] text-[#6B7280]">{record.actorRole}</span>
          )}
        </div>
      ),
    },
    {
      title: "Hành động",
      dataIndex: "action",
      key: "action",
      className: "whitespace-nowrap",
      render: (a: AdminAuditAction) => (
        <span className="text-xs font-medium text-[#E5E7EB]">{ACTION_LABEL[a] || a}</span>
      ),
    },
    {
      title: "Đối tượng",
      key: "target",
      className: "whitespace-nowrap",
      render: (_, record) =>
        record.targetType || record.targetId ? (
          <div className="flex items-center gap-1.5">
            {record.targetType && (
              <span className="rounded border border-white/[0.08] bg-white/[0.04] px-1.5 py-0.5 text-[11px] text-[#D1D7E0]">
                {TARGET_TYPE_LABEL[record.targetType] ?? record.targetType}
              </span>
            )}
            {record.targetId && (
              <span className="max-w-[180px] truncate font-mono text-xs text-[#9BA3B2]">
                {shortenTargetId(record.targetType, record.targetId)}
              </span>
            )}
          </div>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "Lý do / Ghi chú",
      dataIndex: "reason",
      key: "reason",
      render: (reason: string | null) =>
        reason ? (
          <span className="line-clamp-1 max-w-xs text-xs text-[#9BA3B2]">{reason}</span>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "Kết quả",
      dataIndex: "outcome",
      key: "outcome",
      className: "whitespace-nowrap",
      width: 120,
      render: (outcome: AdminAuditOutcome) => {
        const meta = OUTCOME_META[outcome];
        return (
          <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "",
      key: "detail",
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
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">Nhật ký quản trị</h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Theo dõi toàn bộ thao tác vận hành và thay đổi cấu hình hệ thống · Tổng{" "}
            <span className="font-medium text-[#E5E7EB]">{total.toLocaleString("vi-VN")}</span> bản
            ghi
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={() => void loadLogs()}
            disabled={loading}
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Làm mới
          </button>

          <button
            type="button"
            onClick={exportToCsv}
            disabled={!data.length}
            className="inline-flex items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white disabled:opacity-45"
          >
            <Download className="h-3.5 w-3.5" />
            Xuất CSV
          </button>
        </div>
      </div>

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-[#111318] p-3.5">
        <div className="flex flex-1 flex-wrap items-center gap-2.5">
          <Input
            prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
            placeholder="Tìm email, mã đối tượng, lý do, IP..."
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            className="w-full sm:!w-64"
          />

          <Select
            showSearch
            optionFilterProp="label"
            placeholder="Người thực hiện (Email)"
            allowClear
            value={actorUserId}
            onChange={(value) => {
              setActorUserId(value);
              setPage(0);
            }}
            options={actorOptions}
            className="w-full sm:!w-56"
          />

          <Select
            showSearch
            optionFilterProp="label"
            placeholder="Tất cả hành động"
            allowClear
            value={action}
            onChange={(value) => {
              setAction(value);
              setPage(0);
            }}
            options={ACTION_OPTIONS}
            className="w-full sm:!w-60"
          />

          <RangePicker
            placeholder={["Từ ngày", "Đến ngày"]}
            format="DD/MM/YYYY"
            value={dateRange}
            onChange={(range) => {
              setDateRange(range && range[0] && range[1] ? [range[0], range[1]] : null);
              setPage(0);
            }}
          />
        </div>

        {hasFilters && (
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

      {/* Table or Error */}
      {loadError ? (
        <Alert
          type="error"
          showIcon
          title="Không tải được nhật ký quản trị"
          description={loadError}
          action={
            <button
              type="button"
              onClick={() => void loadLogs()}
              className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
            >
              Thử lại
            </button>
          }
        />
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <Table<AdminAuditLogResponse>
            rowKey="id"
            loading={loading}
            size="small"
            columns={columns}
            dataSource={data}
            scroll={{ x: "max-content" }}
            locale={{ emptyText: "Chưa có nhật ký nào khớp bộ lọc" }}
            rowClassName={(record) =>
              record.outcome !== "SUCCESS"
                ? "group cursor-pointer bg-rose-500/[0.05]"
                : "group cursor-pointer"
            }
            onRow={(record) => ({
              onClick: () => setSelectedLog(record),
            })}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              total,
              showSizeChanger: false,
              showTotal: (t, range) => (
                <span className="text-xs text-[#6B7280]">
                  Hiển thị {range[0]}–{range[1]} / {t} bản ghi
                </span>
              ),
              onChange: (newPage) => setPage(newPage - 1),
            }}
          />
        </div>
      )}

      <AuditLogDetailDrawer
        log={selectedLog}
        actionLabels={ACTION_LABEL}
        formatDate={formatDate}
        onClose={() => setSelectedLog(null)}
      />
    </div>
  );
}
