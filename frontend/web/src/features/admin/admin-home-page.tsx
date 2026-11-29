"use client";

import { useEffect, useState } from "react";
import Link from "next/link";
import { Alert, Skeleton, Table } from "antd";
import type { TableProps } from "antd";
import { AlertTriangle, ArrowRight, RefreshCw } from "lucide-react";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditLogResponse,
  type AdminUserStatsResponse,
} from "@/services/admin.service";
import {
  adminTenantService,
  type AdminTenantStatsResponse,
} from "@/services/admin-tenant.service";
import {
  adminPlanService,
  type AdminPlanResponse,
} from "@/services/admin-plan.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { ACTION_LABEL, OUTCOME_LABEL } from "./admin-audit-log-page";

const RECENT_LOGS_SIZE = 10;

interface LoadState<T> {
  data: T | null;
  loading: boolean;
  error: string | null;
}

function useAdminLoad<T>(
  loader: () => Promise<T>,
  errorMessage: string,
  refreshKey: number,
  enabled = true,
) {
  const [state, setState] = useState<LoadState<T>>({
    data: null,
    loading: enabled,
    error: null,
  });

  useEffect(() => {
    if (!enabled) {
      setState({ data: null, loading: false, error: null });
      return;
    }
    let cancelled = false;
    loader()
      .then((data) => {
        if (!cancelled) setState({ data, loading: false, error: null });
      })
      .catch((err: unknown) => {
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
  }, [refreshKey, enabled]);

  return [state, setState] as const;
}

function formatUtcToLocal(value: string): string {
  const hasZone = /([zZ]|[+-]\d{2}:?\d{2})$/.test(value);
  return new Date(hasZone ? value : `${value}Z`).toLocaleString("vi-VN");
}

function formatVnd(amount: number): string {
  return new Intl.NumberFormat("vi-VN").format(amount) + " ₫";
}

const OUTCOME_STYLE: Record<
  AdminAuditLogResponse["outcome"],
  { dot: string; text: string }
> = {
  SUCCESS: { dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DENIED: { dot: "bg-rose-400", text: "text-rose-300" },
  FAILED: { dot: "bg-amber-400", text: "text-amber-200" },
};

export function AdminHomePage() {
  const { isSuperAdmin } = useAdminRole();
  const [refreshKey, setRefreshKey] = useState(0);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);

  const [users, setUsers] = useAdminLoad<AdminUserStatsResponse>(
    () => adminService.getUserStats(),
    "Không tải được số liệu người dùng",
    refreshKey,
  );
  const [tenants, setTenants] = useAdminLoad<AdminTenantStatsResponse>(
    () => adminTenantService.getStats(),
    "Không tải được số liệu workspace",
    refreshKey,
  );
  const [plans, setPlans] = useAdminLoad<AdminPlanResponse[]>(
    () => adminPlanService.listPlans(),
    "Không tải được thông tin gói dịch vụ",
    refreshKey,
  );
  const [logs, setLogs] = useAdminLoad<AdminAuditLogResponse[]>(
    () =>
      adminService
        .listAuditLogs({ page: 0, size: RECENT_LOGS_SIZE })
        .then((page) => page.content),
    "Không tải được hoạt động gần đây",
    refreshKey,
    isSuperAdmin,
  );

  const refresh = () => {
    const loading = { loading: true, error: null };
    setUsers((prev) => ({ ...prev, ...loading }));
    setTenants((prev) => ({ ...prev, ...loading }));
    setPlans((prev) => ({ ...prev, ...loading }));
    if (isSuperAdmin) {
      setLogs((prev) => ({ ...prev, ...loading }));
    }
    setUpdatedAt(new Date());
    setRefreshKey((key) => key + 1);
  };

  const isAnyLoading =
    users.loading || tenants.loading || plans.loading || (isSuperAdmin && logs.loading);

  const pendingUsers = users.data?.byStatus?.PENDING_VERIFICATION ?? 0;
  const suspendedUsers = users.data?.byStatus?.SUSPENDED ?? 0;
  const suspendedTenants = tenants.data?.byStatus?.SUSPENDED ?? 0;
  const deletingTenants = tenants.data?.byStatus?.DELETING ?? 0;

  const attentionItems: { label: string; href: string }[] = [];
  if (pendingUsers > 0) {
    attentionItems.push({
      label: `${pendingUsers} người dùng chờ xác minh`,
      href: "/admin/users?status=PENDING_VERIFICATION",
    });
  }
  if (suspendedUsers > 0) {
    attentionItems.push({
      label: `${suspendedUsers} người dùng bị khoá`,
      href: "/admin/users?status=SUSPENDED",
    });
  }
  if (suspendedTenants > 0) {
    attentionItems.push({
      label: `${suspendedTenants} workspace bị khoá`,
      href: "/admin/tenants?status=SUSPENDED",
    });
  }
  if (deletingTenants > 0) {
    attentionItems.push({
      label: `${deletingTenants} workspace đang chờ xoá`,
      href: "/admin/tenants?status=DELETING",
    });
  }

  const logColumns: TableProps<AdminAuditLogResponse>["columns"] = [
    {
      title: "Thời điểm",
      dataIndex: "createdAt",
      key: "createdAt",
      width: 170,
      render: (val: string) => (
        <span className="whitespace-nowrap text-xs text-[#8B93A1] tabular-nums">
          {formatUtcToLocal(val)}
        </span>
      ),
    },
    {
      title: "Người thực hiện",
      key: "actor",
      width: 210,
      render: (_, record) => (
        <span className="truncate text-xs font-medium text-[#E2E7F0]">
          {record.actorEmail ?? "Hệ thống"}
        </span>
      ),
    },
    {
      title: "Hành động",
      dataIndex: "action",
      key: "action",
      width: 220,
      render: (action: AdminAuditLogResponse["action"]) => (
        <span className="whitespace-nowrap text-xs font-medium text-[#F5F6F8]">
          {ACTION_LABEL[action] ?? action}
        </span>
      ),
    },
    {
      title: "Lý do / Ghi chú",
      dataIndex: "reason",
      key: "reason",
      render: (reason: string | null) => (
        <span className="line-clamp-1 text-xs text-[#8B93A1]">
          {reason || "—"}
        </span>
      ),
    },
    {
      title: "Kết quả",
      dataIndex: "outcome",
      key: "outcome",
      width: 120,
      align: "right",
      render: (outcome: AdminAuditLogResponse["outcome"]) => {
        const meta = OUTCOME_STYLE[outcome] ?? OUTCOME_STYLE.SUCCESS;
        return (
          <span className={`inline-flex items-center gap-1.5 whitespace-nowrap text-xs font-medium ${meta.text}`}>
            <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
            {OUTCOME_LABEL[outcome] ?? outcome}
          </span>
        );
      },
    },
  ];

  return (
    <div className="space-y-5 pb-8">
      {/* Header */}
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-white/[0.07] pb-4">
        <div>
          <h1 className="text-lg font-semibold tracking-tight text-[#F5F6F8] m-0">
            Tổng quan
          </h1>
          <p className="mt-1 text-xs text-[#8B93A1] m-0">
            Theo dõi tình trạng vận hành tài khoản, workspace và gói dịch vụ trên toàn nền tảng
            {updatedAt ? ` · Cập nhật lúc ${updatedAt.toLocaleTimeString("vi-VN")}` : ""}
          </p>
        </div>

        <button
          type="button"
          onClick={refresh}
          disabled={isAnyLoading}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#C8CFD9] transition-colors hover:border-white/[0.2] hover:bg-white/[0.04] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${isAnyLoading ? "animate-spin" : ""}`} />
          <span>Làm mới</span>
        </button>
      </div>

      {/* Operational Attention Bar */}
      {attentionItems.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-500/25 bg-amber-500/[0.06] px-4 py-3">
          <div className="flex items-center gap-2 text-xs font-medium text-amber-200">
            <AlertTriangle className="h-4 w-4 shrink-0 text-amber-300" />
            <span>Hạng mục cần chú ý:</span>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {attentionItems.map((item) => (
              <Link
                key={item.href}
                href={item.href}
                className="inline-flex items-center gap-1 rounded-lg border border-white/[0.1] bg-[#111318]/80 px-2.5 py-1 text-xs font-medium text-[#E2E7F0] transition-colors hover:border-white/[0.22] hover:text-white"
              >
                <span>{item.label}</span>
                <ArrowRight className="h-3 w-3 text-[#8B93A1]" />
              </Link>
            ))}
          </div>
        </div>
      )}

      {/* Row 1: Users & Workspaces Equal-Height Cards */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {/* Users Card */}
        <section className="flex flex-col justify-between rounded-xl border border-white/[0.08] bg-[#111318] p-5">
          <div>
            <div className="mb-4 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">Người dùng</h2>
                <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                  {users.data
                    ? `Vận hành: ${users.data.byRole?.SUPER_ADMIN ?? 0} Super Admin · ${users.data.byRole?.SUPPORT_ADMIN ?? 0} Support Admin`
                    : "Tổng hợp tài khoản hệ thống"}
                </p>
              </div>
              <Link
                href="/admin/users"
                className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
              >
                <span>Quản lý</span>
                <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            {users.error ? (
              <Alert type="error" showIcon title={users.error} />
            ) : users.loading && !users.data ? (
              <Skeleton active paragraph={{ rows: 2 }} />
            ) : (
              <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
                <Link
                  href="/admin/users"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Tổng số</div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {users.data?.total ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=ACTIVE"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Hoạt động</div>
                  <div className="mt-1 text-xl font-semibold text-emerald-300 tabular-nums">
                    {users.data?.byStatus?.ACTIVE ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=PENDING_VERIFICATION"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Chờ xác minh</div>
                  <div className="mt-1 text-xl font-semibold text-amber-200 tabular-nums">
                    {pendingUsers}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=SUSPENDED"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Đã khoá</div>
                  <div className="mt-1 text-xl font-semibold text-rose-300 tabular-nums">
                    {suspendedUsers}
                  </div>
                </Link>
              </div>
            )}
          </div>

          {users.data && (
            <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-white/[0.06] pt-3 text-[11px] text-[#8B93A1]">
              <span>
                Đăng ký mới: <strong className="text-[#D1D7E0]">{users.data.createdLast7Days}</strong> trong 7 ngày ·{" "}
                <strong className="text-[#D1D7E0]">{users.data.createdLast30Days}</strong> trong 30 ngày
              </span>
            </div>
          )}
        </section>

        {/* Workspaces Card */}
        <section className="flex flex-col justify-between rounded-xl border border-white/[0.08] bg-[#111318] p-5">
          <div>
            <div className="mb-4 flex items-center justify-between">
              <div>
                <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">Workspace</h2>
                <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                  Các không gian làm việc doanh nghiệp trên nền tảng
                </p>
              </div>
              <Link
                href="/admin/tenants"
                className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
              >
                <span>Quản lý</span>
                <ArrowRight className="h-3.5 w-3.5" />
              </Link>
            </div>

            {tenants.error ? (
              <Alert type="error" showIcon title={tenants.error} />
            ) : tenants.loading && !tenants.data ? (
              <Skeleton active paragraph={{ rows: 2 }} />
            ) : (
              <div className="grid grid-cols-2 gap-2.5 sm:grid-cols-4">
                <Link
                  href="/admin/tenants"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Tổng số</div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {tenants.data?.total ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=ACTIVE"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Hoạt động</div>
                  <div className="mt-1 text-xl font-semibold text-emerald-300 tabular-nums">
                    {tenants.data?.byStatus?.ACTIVE ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=SUSPENDED"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Đã khoá</div>
                  <div className="mt-1 text-xl font-semibold text-rose-300 tabular-nums">
                    {suspendedTenants}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=DELETING"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Chờ xoá</div>
                  <div className="mt-1 text-xl font-semibold text-[#C8CFD9] tabular-nums">
                    {deletingTenants}
                  </div>
                </Link>
              </div>
            )}
          </div>

          {tenants.data && (
            <div className="mt-4 flex flex-wrap items-center justify-between gap-2 border-t border-white/[0.06] pt-3 text-[11px] text-[#8B93A1]">
              <span>
                Tạo mới: <strong className="text-[#D1D7E0]">{tenants.data.createdLast7Days}</strong> trong 7 ngày ·{" "}
                <strong className="text-[#D1D7E0]">{tenants.data.createdLast30Days}</strong> trong 30 ngày
              </span>
            </div>
          )}
        </section>
      </div>

      {/* Row 2: Subscription Plan Distribution */}
      <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
        <div className="mb-4 flex items-center justify-between">
          <div>
            <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
              Phân bổ gói dịch vụ
            </h2>
            <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
              Giá tháng hiện hành và số lượng workspace đang sử dụng từng gói
            </p>
          </div>
          <Link
            href="/admin/plans"
            className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
          >
            <span>Cấu hình gói</span>
            <ArrowRight className="h-3.5 w-3.5" />
          </Link>
        </div>

        {plans.error ? (
          <Alert type="error" showIcon title={plans.error} />
        ) : plans.loading && !plans.data ? (
          <Skeleton active paragraph={{ rows: 1 }} />
        ) : (
          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            {(plans.data ?? []).map((plan) => {
              const monthly = plan.prices.find(
                (p) => p.billingCycle === "MONTHLY" && p.active,
              );
              return (
                <Link
                  key={plan.id}
                  href="/admin/plans"
                  className="flex items-center justify-between rounded-lg border border-white/[0.06] bg-white/[0.015] px-4 py-3 transition-colors hover:border-white/[0.16]"
                >
                  <div>
                    <div className="flex items-center gap-2">
                      <span className="text-xs font-semibold text-[#F5F6F8]">{plan.name}</span>
                      <span className="rounded border border-white/[0.08] bg-white/[0.03] px-1.5 py-0.5 font-mono text-[10px] text-[#8B93A1]">
                        {plan.code}
                      </span>
                    </div>
                    <div className="mt-1 text-xs text-[#8B93A1] tabular-nums">
                      {monthly ? `${formatVnd(monthly.amountMinor)} / tháng` : "Chưa bật giá tháng"}
                    </div>
                  </div>
                  <div className="text-right">
                    <div className="text-lg font-semibold text-[#F5F6F8] tabular-nums">
                      {plan.activeTenantCount}
                    </div>
                    <div className="text-[11px] text-[#7D8594]">workspace</div>
                  </div>
                </Link>
              );
            })}
          </div>
        )}
      </section>

      {/* Row 3: Recent Admin Activity */}
      {isSuperAdmin && (
        <section className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <div className="flex items-center justify-between border-b border-white/[0.07] px-5 py-4">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
                Hoạt động quản trị gần đây
              </h2>
              <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                {RECENT_LOGS_SIZE} thao tác mới nhất được ghi nhận trên hệ thống
              </p>
            </div>
            <Link
              href="/admin/audit-logs"
              className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
            >
              <span>Xem tất cả</span>
              <ArrowRight className="h-3.5 w-3.5" />
            </Link>
          </div>

          {logs.error ? (
            <div className="p-5">
              <Alert type="error" showIcon title={logs.error} />
            </div>
          ) : (
            <Table<AdminAuditLogResponse>
              rowKey="id"
              loading={logs.loading}
              columns={logColumns}
              dataSource={logs.data ?? []}
              pagination={false}
              locale={{ emptyText: "Chưa có hoạt động quản trị nào" }}
            />
          )}
        </section>
      )}
    </div>
  );
}
