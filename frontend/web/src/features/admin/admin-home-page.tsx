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
  type AdminRevenueStatsResponse,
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

  const effectiveState: LoadState<T> = enabled
    ? state
    : { data: null, loading: false, error: null };

  return [effectiveState, setState] as const;
}

function formatUtcToLocal(value: string): string {
  const hasZone = /([zZ]|[+-]\d{2}:?\d{2})$/.test(value);
  return new Date(hasZone ? value : `${value}Z`).toLocaleString("vi-VN");
}

function formatVnd(amount: number): string {
  return new Intl.NumberFormat("vi-VN").format(amount) + " ₫";
}

function formatShortMonth(ym: string): string {
  const parts = ym.split("-");
  if (parts.length !== 2) return ym;
  return `${parts[1]}/${parts[0].slice(2)}`;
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
  const [revenueMonths, setRevenueMonths] = useState<3 | 6 | 12>(6);
  const [includeSandbox, setIncludeSandbox] = useState(false);
  const [updatedAt, setUpdatedAt] = useState<Date | null>(null);

  const [users, setUsers] = useAdminLoad<AdminUserStatsResponse>(
    () => adminService.getUserStats(),
    "Couldn't load user stats",
    refreshKey,
  );
  const [tenants, setTenants] = useAdminLoad<AdminTenantStatsResponse>(
    () => adminTenantService.getStats(),
    "Couldn't load workspace stats",
    refreshKey,
  );
  const [plans, setPlans] = useAdminLoad<AdminPlanResponse[]>(
    () => adminPlanService.listPlans(),
    "Couldn't load plan details",
    refreshKey,
  );
  const [logs, setLogs] = useAdminLoad<AdminAuditLogResponse[]>(
    () =>
      adminService
        .listAuditLogs({ page: 0, size: RECENT_LOGS_SIZE })
        .then((page) => page.content),
    "Couldn't load recent activity",
    refreshKey,
    isSuperAdmin,
  );
  const [revenue, setRevenue] = useAdminLoad<AdminRevenueStatsResponse>(
    () => adminPlanService.getRevenueStats(revenueMonths, "VND", includeSandbox),
    "Couldn't load paid order statistics",
    refreshKey * 100 + revenueMonths + (includeSandbox ? 100000 : 0),
    isSuperAdmin,
  );

  const refresh = () => {
    const loading = { loading: true, error: null };
    setUsers((prev) => ({ ...prev, ...loading }));
    setTenants((prev) => ({ ...prev, ...loading }));
    setPlans((prev) => ({ ...prev, ...loading }));
    if (isSuperAdmin) {
      setLogs((prev) => ({ ...prev, ...loading }));
      setRevenue((prev) => ({ ...prev, ...loading }));
    }
    setUpdatedAt(new Date());
    setRefreshKey((key) => key + 1);
  };

  const isAnyLoading =
    users.loading ||
    tenants.loading ||
    plans.loading ||
    (isSuperAdmin && (logs.loading || revenue.loading));

  const pendingUsers = users.data?.byStatus?.PENDING_VERIFICATION ?? 0;
  const suspendedUsers = users.data?.byStatus?.SUSPENDED ?? 0;
  const suspendedTenants = tenants.data?.byStatus?.SUSPENDED ?? 0;
  const deletingTenants = tenants.data?.byStatus?.DELETING ?? 0;

  const attentionItems: { label: string; href: string }[] = [];
  if (pendingUsers > 0) {
    attentionItems.push({
      label: `${pendingUsers} users pending verification`,
      href: "/admin/users?status=PENDING_VERIFICATION",
    });
  }
  if (suspendedUsers > 0) {
    attentionItems.push({
      label: `${suspendedUsers} suspended users`,
      href: "/admin/users?status=SUSPENDED",
    });
  }
  if (suspendedTenants > 0) {
    attentionItems.push({
      label: `${suspendedTenants} suspended workspaces`,
      href: "/admin/tenants?status=SUSPENDED",
    });
  }
  if (deletingTenants > 0) {
    attentionItems.push({
      label: `${deletingTenants} workspaces pending deletion`,
      href: "/admin/tenants?status=DELETING",
    });
  }
  if (isSuperAdmin && (revenue.data?.paidProcessingCount ?? 0) > 0) {
    attentionItems.push({
      label: `${revenue.data?.paidProcessingCount} paid orders awaiting activation (${formatVnd(revenue.data?.paidProcessingAmountMinor ?? 0)})`,
      href: "/admin/tenants",
    });
  }
  if (isSuperAdmin && (revenue.data?.unfulfilledPaidReviewCount ?? 0) > 0) {
    attentionItems.push({
      label: `${revenue.data?.unfulfilledPaidReviewCount} paid orders awaiting manual review (${formatVnd(revenue.data?.unfulfilledPaidReviewAmountMinor ?? 0)})`,
      href: "/admin/tenants",
    });
  }

  const logColumns: TableProps<AdminAuditLogResponse>["columns"] = [
    {
      title: "Time",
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
      title: "Actor",
      key: "actor",
      width: 210,
      render: (_, record) => (
        <span className="truncate text-xs font-medium text-[#E2E7F0]">
          {record.actorEmail ?? "System"}
        </span>
      ),
    },
    {
      title: "Action",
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
      title: "Reason / Note",
      dataIndex: "reason",
      key: "reason",
      render: (reason: string | null) => (
        <span className="line-clamp-1 text-xs text-[#8B93A1]">
          {reason || "—"}
        </span>
      ),
    },
    {
      title: "Result",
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
            Overview
          </h1>
          <p className="mt-1 text-xs text-[#8B93A1] m-0">
            Track the health of accounts, workspaces and subscription plans across the platform
            {updatedAt ? ` · Updated at ${updatedAt.toLocaleTimeString("vi-VN")}` : ""}
          </p>
        </div>

        <button
          type="button"
          onClick={refresh}
          disabled={isAnyLoading}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#C8CFD9] transition-colors hover:border-white/[0.2] hover:bg-white/[0.04] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${isAnyLoading ? "animate-spin" : ""}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Operational Attention Bar */}
      {attentionItems.length > 0 && (
        <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-amber-500/25 bg-amber-500/[0.06] px-4 py-3">
          <div className="flex items-center gap-2 text-xs font-medium text-amber-200">
            <AlertTriangle className="h-4 w-4 shrink-0 text-amber-300" />
            <span>Needs attention:</span>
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
                <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">Users</h2>
                <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                  {users.data
                    ? `Operators: ${users.data.byRole?.SUPER_ADMIN ?? 0} Super Admin · ${users.data.byRole?.SUPPORT_ADMIN ?? 0} Support Admin`
                    : "System account summary"}
                </p>
              </div>
              <Link
                href="/admin/users"
                className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
              >
                <span>Manage</span>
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
                  <div className="text-[11px] text-[#8B93A1]">Total</div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {users.data?.total ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=ACTIVE"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Active</div>
                  <div className="mt-1 text-xl font-semibold text-emerald-300 tabular-nums">
                    {users.data?.byStatus?.ACTIVE ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=PENDING_VERIFICATION"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Pending verification</div>
                  <div className="mt-1 text-xl font-semibold text-amber-200 tabular-nums">
                    {pendingUsers}
                  </div>
                </Link>
                <Link
                  href="/admin/users?status=SUSPENDED"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Suspended</div>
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
                New sign-ups: <strong className="text-[#D1D7E0]">{users.data.createdLast7Days}</strong> in 7 days ·{" "}
                <strong className="text-[#D1D7E0]">{users.data.createdLast30Days}</strong> in 30 days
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
                  Business workspaces on the platform
                </p>
              </div>
              <Link
                href="/admin/tenants"
                className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
              >
                <span>Manage</span>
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
                  <div className="text-[11px] text-[#8B93A1]">Total</div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {tenants.data?.total ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=ACTIVE"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Active</div>
                  <div className="mt-1 text-xl font-semibold text-emerald-300 tabular-nums">
                    {tenants.data?.byStatus?.ACTIVE ?? 0}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=SUSPENDED"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Suspended</div>
                  <div className="mt-1 text-xl font-semibold text-rose-300 tabular-nums">
                    {suspendedTenants}
                  </div>
                </Link>
                <Link
                  href="/admin/tenants?status=DELETING"
                  className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3 transition-colors hover:border-white/[0.16]"
                >
                  <div className="text-[11px] text-[#8B93A1]">Pending deletion</div>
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
                New: <strong className="text-[#D1D7E0]">{tenants.data.createdLast7Days}</strong> in 7 days ·{" "}
                <strong className="text-[#D1D7E0]">{tenants.data.createdLast30Days}</strong> in 30 days
              </span>
            </div>
          )}
        </section>
      </div>

      {/* Row 2: Paid & Fulfilled Order Value (Super Admin only) */}
      {isSuperAdmin && (
        <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5 space-y-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
                  Paid &amp; fulfilled order value
                </h2>
                {revenue.data && (
                  <span className="rounded border border-white/[0.08] bg-white/[0.03] px-1.5 py-0.5 text-[10px] font-medium text-[#8B93A1]">
                    {revenue.data.includeSandbox
                      ? `${revenue.data.currency} · Incl. sandbox (excl. mock)`
                      : `${revenue.data.currency} · Production only`}
                  </span>
                )}
                {revenue.loading && revenue.data && (
                  <span className="text-[10px] text-[#8B93A1]">Updating…</span>
                )}
              </div>
              <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                Aggregated from fulfilled PAID order snapshots (Asia/Ho_Chi_Minh). Totals include VAT; refunds &amp; unfulfilled payments are tracked separately.
              </p>
            </div>
            <div className="flex flex-wrap items-center gap-3">
              <div className="inline-flex items-center rounded-lg border border-white/[0.08] bg-white/[0.02] p-0.5 text-[11px]">
                {([3, 6, 12] as const).map((m) => (
                  <button
                    key={m}
                    type="button"
                    onClick={() => {
                      if (m !== revenueMonths) {
                        setRevenue((prev) => ({ ...prev, loading: true, error: null }));
                        setRevenueMonths(m);
                      }
                    }}
                    className={`rounded-md px-2 py-1 font-medium transition-colors cursor-pointer ${
                      revenueMonths === m
                        ? "bg-white/[0.12] text-[#F5F6F8]"
                        : "text-[#8B93A1] hover:text-[#E2E7F0]"
                    }`}
                  >
                    {m}M
                  </button>
                ))}
              </div>
              <label className="inline-flex items-center gap-2 text-xs text-[#9BA3B2] cursor-pointer select-none">
                <input
                  type="checkbox"
                  checked={includeSandbox}
                  onChange={(e) => {
                    setRevenue((prev) => ({ ...prev, loading: true, error: null }));
                    setIncludeSandbox(e.target.checked);
                  }}
                  className="h-3.5 w-3.5 rounded border-white/20 bg-white/5 accent-indigo-500 cursor-pointer"
                />
                <span>Include sandbox</span>
              </label>
            </div>
          </div>

          {revenue.error ? (
            <Alert type="error" showIcon title={revenue.error} />
          ) : revenue.loading && !revenue.data ? (
            <Skeleton active paragraph={{ rows: 3 }} />
          ) : revenue.data ? (
            <div className={`space-y-4 transition-opacity ${revenue.loading ? "opacity-60" : "opacity-100"}`}>
              {/* 4 KPI cards */}
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-2 lg:grid-cols-4">
                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3.5">
                  <div className="text-[11px] text-[#8B93A1]">
                    Paid &amp; fulfilled value (All-time)
                  </div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {formatVnd(revenue.data.totalOrderValueMinor)}
                  </div>
                  <div className="mt-1 text-[11px] text-[#7D8594] tabular-nums">
                    {revenue.data.paidOrderCount} fulfilled orders
                  </div>
                </div>

                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3.5">
                  <div className="flex items-center justify-between gap-2">
                    <span className="text-[11px] text-[#8B93A1]">This month (MTD)</span>
                    {revenue.data.monthOverMonthChangePct !== null && (
                      <span
                        className={`rounded px-1.5 py-0.5 text-[10px] font-semibold tabular-nums ${
                          revenue.data.monthOverMonthChangePct >= 0
                            ? "bg-emerald-500/15 text-emerald-300"
                            : "bg-rose-500/15 text-rose-300"
                        }`}
                      >
                        {revenue.data.monthOverMonthChangePct >= 0 ? "+" : ""}
                        {revenue.data.monthOverMonthChangePct}%
                      </span>
                    )}
                  </div>
                  <div className="mt-1 text-xl font-semibold text-[#F5F6F8] tabular-nums">
                    {formatVnd(revenue.data.currentMonthToDateMinor)}
                  </div>
                  <div className="mt-1 text-[11px] text-[#7D8594] tabular-nums">
                    Prev full month: {formatVnd(revenue.data.previousMonthFullMinor)}
                  </div>
                </div>

                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3.5">
                  <div className="text-[11px] text-[#8B93A1]">
                    Discounts &amp; VAT (All-time)
                  </div>
                  <div className="mt-1.5 space-y-1 text-xs tabular-nums">
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Subtotal</span>
                      <span className="font-medium text-[#E2E7F0]">
                        {formatVnd(revenue.data.totalSubtotalMinor)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Discounts</span>
                      <span className="font-medium text-emerald-300">
                        -{formatVnd(revenue.data.totalDiscountMinor)}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Tax / VAT</span>
                      <span className="font-medium text-[#D1D7E0]">
                        +{formatVnd(revenue.data.totalTaxMinor)}
                      </span>
                    </div>
                  </div>
                </div>

                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3.5">
                  <div className="text-[11px] text-[#8B93A1]">Order health</div>
                  <div className="mt-1.5 space-y-1 text-xs tabular-nums">
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Active pending</span>
                      <span className="font-medium text-[#E2E7F0]">
                        {revenue.data.activePendingPaymentCount}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Paid, awaiting activation</span>
                      <span
                        className={`font-medium ${
                          revenue.data.paidProcessingCount > 0
                            ? "text-amber-300"
                            : "text-[#E2E7F0]"
                        }`}
                      >
                        {revenue.data.paidProcessingCount}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Paid, manual review</span>
                      <span
                        className={`font-medium ${
                          revenue.data.unfulfilledPaidReviewCount > 0
                            ? "text-amber-300"
                            : "text-[#E2E7F0]"
                        }`}
                      >
                        {revenue.data.unfulfilledPaidReviewCount}
                      </span>
                    </div>
                    <div className="flex items-center justify-between">
                      <span className="text-[#8B93A1]">Recorded refunds</span>
                      <span className="font-medium text-[#9BA3B2]">
                        {revenue.data.recordedRefundOrderCount}
                      </span>
                    </div>
                  </div>
                </div>
              </div>

              {/* Monthly bar chart + Plan & Cycle breakdown */}
              <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
                {/* Monthly bar chart */}
                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-4 lg:col-span-2">
                  <div className="mb-3 flex items-center justify-between">
                    <span className="text-xs font-medium text-[#E2E7F0]">
                      Last {revenue.data.months} months ({revenue.data.timezone})
                    </span>
                    <span className="text-[11px] text-[#7D8594]">
                      Hover bars for breakdown
                    </span>
                  </div>
                  {(() => {
                    const maxVal = Math.max(
                      1,
                      ...revenue.data.monthlySeries.map((m) => m.orderValueMinor),
                    );
                    const gridCols =
                      revenue.data.monthlySeries.length <= 3
                        ? "grid-cols-3"
                        : revenue.data.monthlySeries.length <= 6
                          ? "grid-cols-6"
                          : "grid-cols-12";
                    return (
                      <div className={`grid h-36 ${gridCols} items-end gap-2 pt-2`}>
                        {revenue.data.monthlySeries.map((point) => {
                          const heightPct =
                            point.orderValueMinor > 0
                              ? Math.max(8, Math.round((point.orderValueMinor / maxVal) * 100))
                              : 3;
                          const tooltip = [
                            `${point.month}: ${formatVnd(point.orderValueMinor)} (${point.orderCount} orders)`,
                            `Subtotal: ${formatVnd(point.subtotalMinor)}`,
                            `Discount: -${formatVnd(point.discountMinor)}`,
                            `VAT: +${formatVnd(point.taxMinor)}`,
                          ].join("\n");
                          return (
                            <div
                              key={point.month}
                              title={tooltip}
                              className="flex h-full flex-col items-center justify-end gap-1.5"
                            >
                              <div className="text-[10px] text-[#8B93A1] tabular-nums">
                                {point.orderCount > 0 ? point.orderCount : ""}
                              </div>
                              <div className="flex w-full flex-1 items-end justify-center">
                                <div
                                  style={{ height: `${heightPct}%` }}
                                  className={`w-full max-w-[38px] rounded-t-md transition-all ${
                                    point.orderValueMinor > 0
                                      ? "bg-indigo-500/80 hover:bg-indigo-400"
                                      : "bg-white/[0.06]"
                                  }`}
                                />
                              </div>
                              <span className="text-[10px] font-medium text-[#8B93A1] tabular-nums">
                                {formatShortMonth(point.month)}
                              </span>
                            </div>
                          );
                        })}
                      </div>
                    );
                  })()}
                </div>

                {/* Plan & Billing cycle breakdown */}
                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-4 flex flex-col justify-between gap-3">
                  <div>
                    <div className="mb-2.5 text-xs font-medium text-[#E2E7F0]">
                      By plan (All-time)
                    </div>
                    {revenue.data.byPlan.length === 0 ? (
                      <p className="text-xs text-[#7D8594] m-0">
                        No fulfilled paid orders yet.
                      </p>
                    ) : (
                      <div className="space-y-2.5">
                        {revenue.data.byPlan.map((item) => (
                          <div key={item.planCode} className="space-y-1">
                            <div className="flex items-center justify-between text-xs tabular-nums">
                              <span className="font-medium text-[#E2E7F0]">
                                {item.planName}{" "}
                                <span className="text-[10px] text-[#7D8594]">
                                  ({item.orderCount})
                                </span>
                              </span>
                              <span className="text-[#D1D7E0]">
                                {formatVnd(item.orderValueMinor)}
                              </span>
                            </div>
                            <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/[0.06]">
                              <div
                                style={{ width: `${Math.min(100, item.sharePercent)}%` }}
                                className="h-full rounded-full bg-indigo-500/80"
                              />
                            </div>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  {revenue.data.byBillingCycle.length > 0 && (
                    <div className="border-t border-white/[0.06] pt-2.5">
                      <div className="mb-1.5 text-[11px] font-medium text-[#8B93A1]">
                        By billing cycle
                      </div>
                      <div className="flex flex-wrap gap-2">
                        {revenue.data.byBillingCycle.map((c) => (
                          <span
                            key={c.billingCycle}
                            className="rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-1 text-[11px] text-[#D1D7E0] tabular-nums"
                          >
                            {c.billingCycle === "ANNUAL" ? "Annual" : "Monthly"}:{" "}
                            <strong>{formatVnd(c.orderValueMinor)}</strong> ({c.orderCount})
                          </span>
                        ))}
                      </div>
                    </div>
                  )}
                </div>
              </div>
            </div>
          ) : null}
        </section>
      )}

      {/* Row 3: Subscription Plan Distribution */}
      <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
        <div className="mb-4 flex items-center justify-between">
          <div>
            <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
              Plan distribution
            </h2>
            <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
              Current monthly price and number of workspaces on each plan
            </p>
          </div>
          <Link
            href="/admin/plans"
            className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
          >
            <span>Configure plans</span>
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
                      {monthly
                        ? `${formatVnd(monthly.totalMinor ?? monthly.amountMinor)} / month`
                        : "Monthly price not enabled"}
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
                Recent admin activity
              </h2>
              <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                The {RECENT_LOGS_SIZE} most recent actions recorded in the system
              </p>
            </div>
            <Link
              href="/admin/audit-logs"
              className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8]"
            >
              <span>View all</span>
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
              locale={{ emptyText: "No admin activity yet" }}
            />
          )}
        </section>
      )}
    </div>
  );
}
