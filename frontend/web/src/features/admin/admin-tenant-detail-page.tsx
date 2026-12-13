"use client";

import { useCallback, useEffect, useState } from "react";
import Link from "next/link";
import { useParams, useRouter } from "next/navigation";
import { Alert, Empty, Skeleton, Table } from "antd";
import type { TableProps } from "antd";
import {
  ArrowRight,
  ArrowUpRight,
  Check,
  Copy,
  History,
  Lock,
  RefreshCw,
  RotateCcw,
  SlidersHorizontal,
  Trash2,
  Unlock,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditLogResponse,
} from "@/services/admin.service";
import {
  adminTenantService,
  type AdminTenantDetailResponse,
  type AdminTenantDiagnosticsResponse,
  type AdminTenantMemberResponse,
  type TenantMode,
  type TenantStatus,
} from "@/services/admin-tenant.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { UpdateTenantQuotaModal } from "@/components/admin/update-tenant-quota-modal";
import { TenantConnectionHealthCard } from "./tenant-connection-health-card";
import { TenantSubscriptionCard } from "./tenant-subscription-card";

const STATUS_META: Record<TenantStatus, { label: string; dot: string; badge: string }> = {
  ACTIVE: {
    label: "Active",
    dot: "bg-emerald-400",
    badge: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
  },
  SUSPENDED: {
    label: "Suspended",
    dot: "bg-rose-400",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
  TRIAL_EXPIRED: {
    label: "Trial expired",
    dot: "bg-amber-400",
    badge: "border-amber-500/30 bg-amber-500/10 text-amber-200",
  },
  DELETING: {
    label: "Pending deletion",
    dot: "bg-orange-400",
    badge: "border-orange-500/30 bg-orange-500/10 text-orange-300",
  },
  DELETED: {
    label: "Deleted",
    dot: "bg-[#6B7280]",
    badge: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
  },
};

const MODE_LABEL: Record<TenantMode, string> = {
  RAG_MODE: "RAG AI",
  WEBHOOK_MODE: "Webhook",
};

const MEMBER_ROLE_META: Record<string, { label: string; badge: string }> = {
  OWNER: {
    label: "Owner",
    badge: "border-amber-400/30 bg-amber-500/10 text-amber-300",
  },
  ADMIN: {
    label: "Admin",
    badge: "border-sky-400/30 bg-sky-500/10 text-sky-300",
  },
  AGENT: {
    label: "Agent",
    badge: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
  },
};

const MEMBER_STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  ACTIVE: { label: "Active", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  INVITED: { label: "Invited", dot: "bg-amber-400", text: "text-amber-200" },
  SUSPENDED: { label: "Suspended", dot: "bg-rose-400", text: "text-rose-300" },
};

const AUDIT_ACTION_LABELS: Record<string, string> = {
  SUSPEND_TENANT: "Suspend tenant",
  ACTIVATE_TENANT: "Unsuspend tenant",
  DELETE_TENANT: "Delete tenant",
  RESTORE_TENANT: "Restore tenant",
  UPDATE_TENANT_QUOTA: "Update quota & mode",
  SUSPEND_SUBSCRIPTION: "Suspend subscription",
  LIFT_SUBSCRIPTION_SUSPENSION: "Lift subscription suspension",
  RESOLVE_BILLING_ORDER_REVIEW: "Resolve billing order review",
};

const LOCK_TOGGLEABLE_STATUSES: TenantStatus[] = ["ACTIVE", "SUSPENDED"];

type ActiveModal = "status" | "delete" | "restore" | "quota" | null;

function formatDate(value: string | null): string {
  if (!value) return "Not recorded";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

function getInitials(name: string, fallback: string): string {
  const source = name.trim() || fallback;
  const parts = source.split(/\s+/);
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return (parts[0][0] + parts[parts.length - 1][0]).toUpperCase();
}

function QuotaTile({
  label,
  used,
  limit,
  unit,
}: {
  label: string;
  used?: number | null;
  limit: number | null;
  unit?: string;
}) {
  const pct =
    used != null && limit != null && limit > 0
      ? Math.min(100, Math.round((used / limit) * 100))
      : null;

  return (
    <div className="rounded-lg border border-white/[0.06] bg-[#141720] p-3.5">
      <div className="text-xs text-[#9BA3B2]">{label}</div>
      <div className="mt-1.5 flex items-baseline gap-1.5 tabular-nums">
        {used != null ? (
          <>
            <span className="text-lg font-semibold text-[#F5F6F8]">
              {used.toLocaleString("vi-VN")}
            </span>
            <span className="text-xs text-[#6B7280]">
              / {limit != null ? limit.toLocaleString("vi-VN") : "∞"}
              {unit ? ` ${unit}` : ""}
            </span>
          </>
        ) : (
          <span className="text-lg font-semibold text-[#F5F6F8]">
            {limit != null ? limit.toLocaleString("vi-VN") : "Unlimited"}
            {limit != null && unit ? (
              <span className="ml-1 text-xs font-normal text-[#9BA3B2]">{unit}</span>
            ) : null}
          </span>
        )}
      </div>
      {pct != null && (
        <div className="mt-2.5 h-1 w-full overflow-hidden rounded-full bg-white/[0.07]">
          <div
            className={`h-full rounded-full transition-all ${
              pct >= 90 ? "bg-rose-400" : pct >= 75 ? "bg-amber-400" : "bg-emerald-400/80"
            }`}
            style={{ width: `${pct}%` }}
          />
        </div>
      )}
    </div>
  );
}

export function AdminTenantDetailPage() {
  const params = useParams<{ tenantId: string }>();
  const router = useRouter();
  const { isSuperAdmin } = useAdminRole();

  const [detail, setDetail] = useState<AdminTenantDetailResponse | null>(null);
  const [recentAudits, setRecentAudits] = useState<AdminAuditLogResponse[]>([]);
  const [activeChannelCount, setActiveChannelCount] = useState<number | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeModal, setActiveModal] = useState<ActiveModal>(null);
  const [submitting, setSubmitting] = useState(false);
  const [copiedKey, setCopiedKey] = useState<string | null>(null);

  const tenantId = params.tenantId;

  const loadDetail = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      setRecentAudits([]);
      const [result, auditPage] = await Promise.all([
        adminTenantService.getById(tenantId),
        isSuperAdmin
          ? adminService.listAuditLogs({ targetId: tenantId, page: 0, size: 20 }).catch(() => null)
          : Promise.resolve(null),
      ]);
      setDetail(result);
      if (auditPage) {
        setRecentAudits(
          auditPage.content.filter((item) => item.targetId === tenantId).slice(0, 8),
        );
      }
    } catch (err) {
      setLoadError(err instanceof ApiError ? err.message : "Couldn't load tenant details");
    } finally {
      setLoading(false);
    }
  }, [tenantId, isSuperAdmin]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadDetail(), 0);
    return () => window.clearTimeout(timer);
  }, [loadDetail]);

  const handleDiagnosticsLoaded = useCallback((diag: AdminTenantDiagnosticsResponse) => {
    if (diag.channelsUnavailable) {
      setActiveChannelCount(null);
      return;
    }
    const active = diag.channels.filter((c) => !c.deletedAt && c.active).length;
    setActiveChannelCount(active);
  }, []);

  const handleCopy = (key: string, value: string, label: string) => {
    void navigator.clipboard.writeText(value);
    setCopiedKey(key);
    toast.success(`Copied ${label}`);
    window.setTimeout(() => {
      setCopiedKey((prev) => (prev === key ? null : prev));
    }, 1500);
  };

  const closeModal = () => setActiveModal(null);

  const runAction = async (action: () => Promise<void>, successMessage: string) => {
    try {
      setSubmitting(true);
      await action();
      toast.success(successMessage);
      closeModal();
      await loadDetail();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Action failed. Please try again.");
    } finally {
      setSubmitting(false);
    }
  };

  if (loading && !detail) {
    return <Skeleton active paragraph={{ rows: 8 }} />;
  }

  if (loadError || !detail) {
    return (
      <Alert
        type="error"
        title="Couldn't load tenant details"
        description={loadError || undefined}
        showIcon
        action={
          <button
            type="button"
            onClick={() => void loadDetail()}
            className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
          >
            Retry
          </button>
        }
      />
    );
  }

  const { tenant, members, owner, membersUnavailable } = detail;
  const statusMeta = STATUS_META[tenant.status];
  const canToggleLock = LOCK_TOGGLEABLE_STATUSES.includes(tenant.status);
  const canDelete = LOCK_TOGGLEABLE_STATUSES.includes(tenant.status);
  const canRestore = tenant.status === "DELETING";
  const isSuspended = tenant.status === "SUSPENDED";

  const memberColumns: TableProps<AdminTenantMemberResponse>["columns"] = [
    {
      title: "Member",
      key: "member",
      render: (_: unknown, record) => (
        <div className="flex items-center gap-3">
          <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-white/[0.1] bg-[#181C24] text-xs font-semibold text-[#D1D7E0]">
            {getInitials(record.name, record.email)}
          </div>
          <div className="min-w-0">
            <div className="truncate text-sm font-medium text-[#F5F6F8]">
              {record.name || "No name set"}
            </div>
            <div className="truncate text-xs text-[#6B7280]">{record.email}</div>
          </div>
        </div>
      ),
    },
    {
      title: "Role",
      dataIndex: "role",
      key: "role",
      className: "whitespace-nowrap",
      render: (role: string) => {
        const meta = MEMBER_ROLE_META[role] ?? {
          label: role,
          badge: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
        };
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
      title: "Status",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      render: (status: string) => {
        const meta = MEMBER_STATUS_META[status] ?? {
          label: status,
          dot: "bg-[#6B7280]",
          text: "text-[#9BA3B2]",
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
      title: "Joined",
      dataIndex: "joinedAt",
      key: "joinedAt",
      className: "whitespace-nowrap",
      render: (joinedAt: string) => (
        <span className="text-xs text-[#9BA3B2]">{formatDate(joinedAt)}</span>
      ),
    },
    {
      title: "",
      key: "action",
      width: 88,
      align: "right",
      className: "whitespace-nowrap",
      render: () => (
        <span className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition group-hover:text-[#F5F6F8]">
          Profile
          <ArrowRight className="h-3.5 w-3.5" />
        </span>
      ),
    },
  ];

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div className="flex flex-col gap-2">
          <div className="flex flex-wrap items-center gap-2.5">
            <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">{tenant.name}</h1>
            <span
              className={`inline-flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-xs font-medium ${statusMeta.badge}`}
            >
              <span className={`h-1.5 w-1.5 rounded-full ${statusMeta.dot}`} />
              {statusMeta.label}
            </span>
            <span className="inline-flex items-center rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs font-medium text-[#9BA3B2]">
              {MODE_LABEL[tenant.activeMode] ?? tenant.activeMode}
            </span>
          </div>

          <div className="flex flex-wrap items-center gap-3 text-xs text-[#6B7280]">
            <button
              type="button"
              onClick={() => handleCopy("slug", tenant.slug, "slug")}
              className="inline-flex items-center gap-1 font-mono transition hover:text-[#D1D7E0]"
            >
              slug: {tenant.slug}
              {copiedKey === "slug" ? (
                <Check className="h-3 w-3 text-emerald-400" />
              ) : (
                <Copy className="h-3 w-3" />
              )}
            </button>
            <span>·</span>
            <button
              type="button"
              onClick={() => handleCopy("id", tenant.id, "Tenant ID")}
              className="inline-flex items-center gap-1 font-mono transition hover:text-[#D1D7E0]"
            >
              ID: {tenant.id}
              {copiedKey === "id" ? (
                <Check className="h-3 w-3 text-emerald-400" />
              ) : (
                <Copy className="h-3 w-3" />
              )}
            </button>
            {tenant.appId && (
              <>
                <span>·</span>
                <button
                  type="button"
                  onClick={() => handleCopy("appId", tenant.appId, "App ID")}
                  className="inline-flex items-center gap-1 font-mono transition hover:text-[#D1D7E0]"
                >
                  App ID: {tenant.appId}
                  {copiedKey === "appId" ? (
                    <Check className="h-3 w-3 text-emerald-400" />
                  ) : (
                    <Copy className="h-3 w-3" />
                  )}
                </button>
              </>
            )}
          </div>
        </div>

        <button
          type="button"
          onClick={() => void loadDetail()}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          Refresh
        </button>
      </div>

      {/* Main 2-column grid */}
      <div className="grid grid-cols-1 items-start gap-5 lg:grid-cols-12">
        {/* Left Column */}
        <div className={`flex flex-col gap-5 ${isSuperAdmin ? "lg:col-span-8" : "lg:col-span-12"}`}>
          {/* Info & Quota */}
          <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
            <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/[0.06] px-5 py-4">
              <div className="flex flex-wrap items-center gap-2">
                <h2 className="text-sm font-semibold text-[#F5F6F8]">Details &amp; limits</h2>
                {tenant.planCode && (
                  <span className="inline-flex items-center rounded-md border border-white/[0.1] bg-white/[0.04] px-2 py-0.5 text-xs font-medium text-[#D1D7E0]">
                    Plan {tenant.planName ?? tenant.planCode}
                  </span>
                )}
              </div>
              <Link
                href="/admin/plans"
                className="inline-flex items-center gap-1 text-xs text-[#9BA3B2] transition hover:text-[#F5F6F8]"
              >
                Manage plans
                <ArrowUpRight className="h-3.5 w-3.5" />
              </Link>
            </div>
            <div className="flex flex-col gap-5 p-5">
              {/* Quota tiles */}
              <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
                <QuotaTile
                  label="Agents"
                  used={!membersUnavailable ? members.length : null}
                  limit={tenant.maxAgents}
                />
                <QuotaTile
                  label="Active channels"
                  used={activeChannelCount}
                  limit={tenant.maxChannels}
                />
                <QuotaTile
                  label="Max KB storage"
                  limit={tenant.maxKbSizeMb}
                  unit="MB"
                />
              </div>

              {/* Metadata grid */}
              <div className="grid grid-cols-1 gap-x-6 gap-y-3 border-t border-white/[0.06] pt-4 text-xs sm:grid-cols-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-[#6B7280]">Owner</span>
                  {owner ? (
                    <Link
                      href={`/admin/users/${owner.userId}`}
                      className="inline-flex items-center gap-1 font-medium text-[#E5E7EB] transition hover:text-white"
                    >
                      {owner.email}
                      <ArrowUpRight className="h-3 w-3 text-[#9BA3B2]" />
                    </Link>
                  ) : (
                    <span className="text-[#9BA3B2]">—</span>
                  )}
                </div>

                <div className="flex items-center justify-between gap-2">
                  <span className="text-[#6B7280]">Operating mode</span>
                  <span className="font-medium text-[#D1D7E0]">
                    {MODE_LABEL[tenant.activeMode] ?? tenant.activeMode}
                  </span>
                </div>

                <div className="flex items-center justify-between gap-2">
                  <span className="text-[#6B7280]">Created</span>
                  <span className="text-[#D1D7E0]">{formatDate(tenant.createdAt)}</span>
                </div>

                <div className="flex items-center justify-between gap-2">
                  <span className="text-[#6B7280]">Last updated</span>
                  <span className="text-[#D1D7E0]">{formatDate(tenant.updatedAt)}</span>
                </div>

                {tenant.status === "DELETING" && (
                  <div className="flex items-center justify-between gap-2 sm:col-span-2">
                    <span className="text-orange-300">Restore deadline</span>
                    <span className="font-medium text-orange-200">
                      {formatDate(tenant.deletedAt)}
                    </span>
                  </div>
                )}
              </div>
            </div>
          </section>

          {/* Subscription & Quotas */}
          <TenantSubscriptionCard
            tenantId={tenant.id}
            isSuperAdmin={isSuperAdmin}
            onUpdated={() => void loadDetail()}
          />

          {/* Connection Health */}
          <TenantConnectionHealthCard
            tenantId={tenant.id}
            onDiagnosticsLoaded={handleDiagnosticsLoaded}
          />

          {/* Members */}
          <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
            <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-4">
              <div className="flex items-center gap-2">
                <h2 className="text-sm font-semibold text-[#F5F6F8]">Members</h2>
                {!membersUnavailable && (
                  <span className="rounded-md border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-xs text-[#9BA3B2]">
                    {members.length}
                  </span>
                )}
              </div>
              {owner && (
                <Link
                  href={`/admin/users/${owner.userId}`}
                  className="inline-flex items-center gap-1 text-xs text-[#9BA3B2] transition hover:text-[#F5F6F8]"
                >
                  Owner: <span className="font-medium text-[#D1D7E0]">{owner.email}</span>
                  <ArrowUpRight className="h-3 w-3" />
                </Link>
              )}
            </div>

            <div className="p-5">
              {membersUnavailable && (
                <Alert
                  type="warning"
                  showIcon
                  className="!mb-4"
                  title="Couldn't load the member list right now"
                  description="Member data isn't available yet. Click Refresh in a few minutes."
                />
              )}

              {members.length === 0 && !membersUnavailable ? (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={
                    <span className="text-xs text-[#6B7280]">No members yet</span>
                  }
                />
              ) : (
                <Table<AdminTenantMemberResponse>
                  rowKey="id"
                  size="small"
                  pagination={false}
                  scroll={{ x: "max-content" }}
                  columns={memberColumns}
                  dataSource={members}
                  onRow={(record) => ({
                    onClick: () => router.push(`/admin/users/${record.userId}`),
                    className: "group cursor-pointer",
                  })}
                />
              )}
            </div>
          </section>

          {/* Recent Admin Activity for this Tenant */}
          {isSuperAdmin && (
            <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
              <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-4">
                <div className="flex items-center gap-2">
                  <History className="h-4 w-4 text-[#9BA3B2]" />
                  <h2 className="text-sm font-semibold text-[#F5F6F8]">
                    Recent admin activity
                  </h2>
                </div>
                <Link
                  href="/admin/audit-logs"
                  className="inline-flex items-center gap-1 text-xs text-[#9BA3B2] transition hover:text-[#F5F6F8]"
                >
                  View log
                  <ArrowUpRight className="h-3.5 w-3.5" />
                </Link>
              </div>

              <div className="p-5">
                {recentAudits.length === 0 ? (
                  <p className="text-xs text-[#6B7280]">
                    No admin actions recorded on this workspace yet.
                  </p>
                ) : (
                  <div className="divide-y divide-white/[0.06]">
                    {recentAudits.map((log) => (
                      <div
                        key={log.id}
                        className="flex flex-wrap items-start justify-between gap-2 py-3 first:pt-0 last:pb-0"
                      >
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <span className="text-xs font-medium text-[#F5F6F8]">
                              {AUDIT_ACTION_LABELS[log.action] ?? log.action}
                            </span>
                            <span className="text-xs text-[#6B7280]">
                              by {log.actorEmail ?? "system"}
                            </span>
                          </div>
                          {log.reason && (
                            <p className="mt-0.5 text-xs text-[#9BA3B2]">{log.reason}</p>
                          )}
                        </div>
                        <span className="shrink-0 text-[11px] tabular-nums text-[#6B7280]">
                          {formatDate(log.createdAt)}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </section>
          )}
        </div>

        {/* Right Sticky Column: Admin Actions */}
        {isSuperAdmin && (
          <aside className="flex flex-col gap-4 lg:sticky lg:top-6 lg:col-span-4">
            <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
              <div className="border-b border-white/[0.06] px-5 py-4">
                <h2 className="text-sm font-semibold text-[#F5F6F8]">Admin actions</h2>
              </div>

              <div className="flex flex-col gap-4 p-5">
                {/* Configuration action */}
                <div>
                  <button
                    type="button"
                    onClick={() => setActiveModal("quota")}
                    className="flex w-full items-center justify-center gap-2 rounded-lg bg-[#F5F6F8] px-3.5 py-2.5 text-xs font-semibold text-[#0B0D12] transition hover:bg-white"
                  >
                    <SlidersHorizontal className="h-3.5 w-3.5" />
                    Change operating mode
                  </button>
                  <p className="mt-1.5 text-[11px] text-[#6B7280]">
                    Switch processing between RAG AI and Webhook. Usage limits are managed
                    by the subscription plan.
                  </p>
                </div>

                {/* Danger / lifecycle zone */}
                {(canToggleLock || canDelete || canRestore) && (
                  <div className="flex flex-col gap-3 border-t border-white/[0.06] pt-4">
                    <span className="text-[11px] font-semibold uppercase tracking-wider text-[#6B7280]">
                      Lifecycle status
                    </span>

                    {canToggleLock && (
                      <div>
                        <button
                          type="button"
                          onClick={() => setActiveModal("status")}
                          className={
                            isSuspended
                              ? "flex w-full items-center justify-center gap-2 rounded-lg border border-emerald-500/35 bg-emerald-500/10 px-3.5 py-2 text-xs font-medium text-emerald-300 transition hover:bg-emerald-500/15"
                              : "flex w-full items-center justify-center gap-2 rounded-lg border border-rose-500/35 bg-rose-500/10 px-3.5 py-2 text-xs font-medium text-rose-300 transition hover:bg-rose-500/15"
                          }
                        >
                          {isSuspended ? (
                            <>
                              <Unlock className="h-3.5 w-3.5" />
                              Unsuspend tenant
                            </>
                          ) : (
                            <>
                              <Lock className="h-3.5 w-3.5" />
                              Suspend tenant
                            </>
                          )}
                        </button>
                        <p className="mt-1 text-[11px] text-[#6B7280]">
                          {isSuspended
                            ? "Restore access for all members right away."
                            : "Temporarily block all access to the workspace until it is unsuspended."}
                        </p>
                      </div>
                    )}

                    {canDelete && (
                      <div>
                        <button
                          type="button"
                          onClick={() => setActiveModal("delete")}
                          className="flex w-full items-center justify-center gap-2 rounded-lg border border-rose-500/30 bg-transparent px-3.5 py-2 text-xs font-medium text-rose-300 transition hover:bg-rose-500/10"
                        >
                          <Trash2 className="h-3.5 w-3.5" />
                          Delete tenant
                        </button>
                        <p className="mt-1 text-[11px] text-[#6B7280]">
                          Moves the workspace to pending deletion. It can still be restored within the grace period.
                        </p>
                      </div>
                    )}

                    {canRestore && (
                      <div>
                        <button
                          type="button"
                          onClick={() => setActiveModal("restore")}
                          className="flex w-full items-center justify-center gap-2 rounded-lg border border-emerald-500/35 bg-emerald-500/10 px-3.5 py-2 text-xs font-medium text-emerald-300 transition hover:bg-emerald-500/15"
                        >
                          <RotateCcw className="h-3.5 w-3.5" />
                          Restore tenant
                        </button>
                        <p className="mt-1 text-[11px] text-[#6B7280]">
                          Cancel the scheduled deletion and make the workspace active again.
                        </p>
                      </div>
                    )}
                  </div>
                )}
              </div>
            </section>
          </aside>
        )}
      </div>

      {/* Modals */}
      <ReasonConfirmModal
        open={activeModal === "status"}
        title={isSuspended ? "Unsuspend tenant" : "Suspend tenant"}
        description={
          isSuspended
            ? "Members will regain access to the workspace immediately."
            : "Every request to this workspace (except the workspace list page) will be blocked until it is unsuspended."
        }
        confirmText={isSuspended ? "Unsuspend" : "Suspend tenant"}
        danger={!isSuspended}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () =>
              adminTenantService
                .changeStatus(tenant.id, { status: isSuspended ? "ACTIVE" : "SUSPENDED", reason })
                .then(() => undefined),
            isSuspended ? "Tenant unsuspended" : "Tenant suspended",
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "delete"}
        title="Delete tenant"
        description="The workspace moves to pending deletion and members lose access immediately. It can be restored within the grace period."
        confirmText="Delete tenant"
        danger
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminTenantService.delete(tenant.id, reason).then(() => undefined),
            "Tenant scheduled for deletion",
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "restore"}
        title="Restore tenant"
        description="The workspace becomes active again and members regain access immediately."
        confirmText="Restore"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminTenantService.restore(tenant.id, reason).then(() => undefined),
            "Tenant restored",
          )
        }
      />

      <UpdateTenantQuotaModal
        open={activeModal === "quota"}
        tenant={tenant}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(values) =>
          runAction(
            () => adminTenantService.updateQuota(tenant.id, values).then(() => undefined),
            "Operating mode updated",
          )
        }
      />
    </div>
  );
}
