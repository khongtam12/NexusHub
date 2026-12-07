"use client";

import { useCallback, useEffect, useState } from "react";
import { useParams, useRouter } from "next/navigation";
import { Alert, Skeleton, Table } from "antd";
import {
  ArrowUpRight,
  Building2,
  Check,
  Copy,
  History,
  KeyRound,
  Lock,
  LogOut,
  RefreshCw,
  Shield,
  Unlock,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminService,
  type AdminAuditLogResponse,
  type AdminUserDetailResponse,
  type SystemRole,
  type TenantMembershipResponse,
  type UserStatus,
} from "@/services/admin.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { useAuthStore } from "@/stores/auth-store";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { ChangeSystemRoleModal } from "@/components/admin/change-system-role-modal";

const STATUS_META: Record<UserStatus, { label: string; dot: string; badge: string }> = {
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
  PENDING_VERIFICATION: {
    label: "Pending verification",
    dot: "bg-amber-400",
    badge: "border-amber-500/30 bg-amber-500/10 text-amber-200",
  },
};

const ROLE_META: Record<SystemRole, { label: string; badge: string }> = {
  SUPER_ADMIN: {
    label: "Super admin (SUPER_ADMIN)",
    badge: "border-amber-400/30 bg-amber-500/10 text-amber-300",
  },
  SUPPORT_ADMIN: {
    label: "Support admin (SUPPORT_ADMIN)",
    badge: "border-sky-400/30 bg-sky-500/10 text-sky-300",
  },
  USER: {
    label: "User (USER)",
    badge: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
  },
};

const AUDIT_ACTION_LABELS: Record<string, string> = {
  CREATE_ADMIN_ACCOUNT: "Create operator account",
  CHANGE_SYSTEM_ROLE: "Change system role",
  SUSPEND_USER: "Suspend account",
  ACTIVATE_USER: "Unsuspend account",
  FORCE_LOGOUT: "Force sign-out",
  SEND_PASSWORD_RESET: "Send password reset code",
};

type ActiveModal = "role" | "status" | "logout" | "passwordReset" | null;

function formatDate(value: string | null): string {
  return value ? new Date(value).toLocaleString("vi-VN") : "Not recorded";
}

function getInitials(firstName: string | null, lastName: string | null, email: string): string {
  const full = [firstName, lastName].filter(Boolean).join(" ").trim();
  if (full) {
    const parts = full.split(/\s+/);
    return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : "")).toUpperCase();
  }
  return email.slice(0, 2).toUpperCase();
}

export function AdminUserDetailPage() {
  const params = useParams<{ userId: string }>();
  const router = useRouter();
  const { isSuperAdmin } = useAdminRole();
  const currentUserId = useAuthStore((state) => state.user?.id);

  const [detail, setDetail] = useState<AdminUserDetailResponse | null>(null);
  const [recentAudits, setRecentAudits] = useState<AdminAuditLogResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [activeModal, setActiveModal] = useState<ActiveModal>(null);
  const [submitting, setSubmitting] = useState(false);
  const [copiedEmail, setCopiedEmail] = useState(false);
  const [avatarFailed, setAvatarFailed] = useState(false);

  const userId = params.userId;

  const loadDetail = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      setRecentAudits([]);
      const [result, auditPage] = await Promise.all([
        adminService.getUserById(userId),
        isSuperAdmin
          ? adminService.listAuditLogs({ targetId: userId, page: 0, size: 20 }).catch(() => null)
          : Promise.resolve(null),
      ]);
      setDetail(result);
      if (auditPage) {
        setRecentAudits(
          auditPage.content.filter((item) => item.targetId === userId).slice(0, 8),
        );
      }
    } catch (err) {
      setLoadError(err instanceof ApiError ? err.message : "Couldn't load user details");
    } finally {
      setLoading(false);
    }
  }, [userId, isSuperAdmin]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadDetail(), 0);
    return () => window.clearTimeout(timer);
  }, [loadDetail]);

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
    return <Skeleton active paragraph={{ rows: 6 }} />;
  }

  if (loadError || !detail) {
    return (
      <Alert
        type="error"
        title="Couldn't load user details"
        description={loadError || undefined}
        showIcon
      />
    );
  }

  const { user, memberships, membershipsUnavailable } = detail;
  const fullName = [user.firstName, user.lastName].filter(Boolean).join(" ").trim();
  const initials = getInitials(user.firstName, user.lastName, user.email);
  const isSelf = currentUserId === user.id;
  const isCustomerAccount = user.systemRole === "USER";
  const isSuspended = user.status === "SUSPENDED";
  const statusMeta = STATUS_META[user.status] ?? STATUS_META.ACTIVE;
  const roleMeta = ROLE_META[user.systemRole] ?? ROLE_META.USER;

  const copyEmail = async () => {
    try {
      await navigator.clipboard.writeText(user.email);
      setCopiedEmail(true);
      toast.success("Email copied");
      setTimeout(() => setCopiedEmail(false), 1500);
    } catch {
      toast.error("Couldn't copy email");
    }
  };

  const membershipColumns = [
    {
      title: "Workspace / Tenant ID",
      dataIndex: "tenantId",
      key: "tenantId",
      render: (tenantId: string) => (
        <button
          type="button"
          onClick={() => router.push(`/admin/tenants/${encodeURIComponent(tenantId)}`)}
          className="inline-flex items-center gap-1 font-mono text-xs font-medium text-[#E2E7F0] transition-colors hover:text-white cursor-pointer"
        >
          <span>{tenantId}</span>
          <ArrowUpRight className="h-3.5 w-3.5 text-[#8B93A1]" />
        </button>
      ),
    },
    {
      title: "Workspace role",
      dataIndex: "role",
      key: "role",
      render: (role: string) => (
        <span className="rounded border border-white/[0.1] bg-white/[0.04] px-2 py-0.5 text-[11px] font-medium text-[#D1D7E0]">
          {role}
        </span>
      ),
    },
    {
      title: "Status",
      dataIndex: "status",
      key: "status",
      render: (mStatus: string) => (
        <span className="text-xs text-[#C8CFD9]">{mStatus}</span>
      ),
    },
    {
      title: "Joined",
      dataIndex: "joinedAt",
      key: "joinedAt",
      render: (joinedAt: string) => (
        <span className="text-xs text-[#8B93A1] tabular-nums">{formatDate(joinedAt)}</span>
      ),
    },
  ];

  return (
    <div className="space-y-5 pb-8">
      {/* Profile Header Card */}
      <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/[0.08] bg-[#111318] p-5">
        <div className="flex items-center gap-4 min-w-0">
          {user.avatarUrl && !avatarFailed ? (
            /* eslint-disable-next-line @next/next/no-img-element */
            <img
              src={user.avatarUrl}
              alt={fullName || user.email}
              onError={() => setAvatarFailed(true)}
              className="h-12 w-12 shrink-0 rounded-full border border-white/[0.12] object-cover"
            />
          ) : (
            <div className="flex h-12 w-12 shrink-0 items-center justify-center rounded-full border border-white/[0.12] bg-white/[0.05] text-sm font-semibold text-[#F5F6F8]">
              {initials}
            </div>
          )}
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <h1 className="truncate text-lg font-semibold text-[#F5F6F8] m-0">
                {fullName || user.email}
              </h1>
              <span
                className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-0.5 text-[11px] font-medium ${statusMeta.badge}`}
              >
                <span className={`h-1.5 w-1.5 rounded-full ${statusMeta.dot}`} />
                {statusMeta.label}
              </span>
              <span
                className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-medium ${roleMeta.badge}`}
              >
                {roleMeta.label}
              </span>
            </div>
            <div className="mt-1 flex items-center gap-2 text-xs text-[#8B93A1]">
              <span className="truncate">{user.email}</span>
              <button
                type="button"
                onClick={() => void copyEmail()}
                title="Copy email"
                className="inline-flex items-center gap-1 rounded px-1.5 py-0.5 text-[11px] text-[#8B93A1] transition-colors hover:bg-white/[0.06] hover:text-[#F5F6F8] cursor-pointer"
              >
                {copiedEmail ? (
                  <Check className="h-3 w-3 text-emerald-400" />
                ) : (
                  <Copy className="h-3 w-3" />
                )}
              </button>
            </div>
          </div>
        </div>

        <button
          type="button"
          onClick={() => void loadDetail()}
          disabled={loading}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#C8CFD9] transition-colors hover:border-white/[0.2] hover:bg-white/[0.04] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          <span>Refresh</span>
        </button>
      </div>

      {/* Main 2-Column Content */}
      <div className="grid grid-cols-1 gap-5 lg:grid-cols-3">
        {/* Left 2 Columns: Account Info, Workspaces, Recent Audits */}
        <div className="space-y-5 lg:col-span-2">
          {/* Account Info */}
          <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
            <h2 className="mb-4 text-sm font-semibold text-[#F5F6F8] m-0">
              Account details
            </h2>
            <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
              <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3">
                <div className="text-[11px] text-[#7D8594]">Full name</div>
                <div className="mt-1 text-xs font-medium text-[#E2E7F0]">
                  {fullName || "Not set"}
                </div>
              </div>

              <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3">
                <div className="text-[11px] text-[#7D8594]">Account ID</div>
                <div className="mt-1 truncate font-mono text-xs text-[#C8CFD9]">{user.id}</div>
              </div>

              <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3">
                <div className="text-[11px] text-[#7D8594]">Last active workspace</div>
                <div className="mt-1 text-xs font-medium text-[#E2E7F0]">
                  {user.lastActiveTenantId ? (
                    <button
                      type="button"
                      onClick={() =>
                        router.push(
                          `/admin/tenants/${encodeURIComponent(user.lastActiveTenantId!)}`,
                        )
                      }
                      className="inline-flex items-center gap-1 font-mono text-xs text-[#F5F6F8] underline decoration-white/25 underline-offset-4 transition-colors hover:decoration-white cursor-pointer"
                    >
                      <span>{user.lastActiveTenantId}</span>
                      <ArrowUpRight className="h-3.5 w-3.5 text-[#8B93A1]" />
                    </button>
                  ) : (
                    <span className="text-[#7D8594]">None</span>
                  )}
                </div>
              </div>

              <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-3">
                <div className="text-[11px] text-[#7D8594]">Created / Updated</div>
                <div className="mt-1 text-xs text-[#C8CFD9] tabular-nums">
                  {formatDate(user.createdAt)}
                </div>
              </div>
            </div>
          </section>

          {/* Workspaces */}
          <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
            <div className="mb-4 flex items-center justify-between">
              <div className="flex items-center gap-2">
                <Building2 className="h-4 w-4 text-[#8B93A1]" />
                <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
                  Workspace tham gia ({memberships.length})
                </h2>
              </div>
            </div>

            {membershipsUnavailable && (
              <Alert
                type="warning"
                showIcon
                className="!mb-4"
                title="Couldn't load the workspace list right now"
                description="Workspace data isn't available yet. Click Refresh in a few minutes."
              />
            )}

            {memberships.length === 0 && !membershipsUnavailable ? (
              <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-6 text-center">
                <div className="text-xs font-medium text-[#C8CFD9]">
                  No member records in membership-service
                </div>
                {user.lastActiveTenantId && (
                  <p className="mt-1.5 text-[11px] text-[#8B93A1] m-0">
                    This account's last active workspace is{" "}
                    <button
                      type="button"
                      onClick={() =>
                        router.push(
                          `/admin/tenants/${encodeURIComponent(user.lastActiveTenantId!)}`,
                        )
                      }
                      className="font-mono text-[#E2E7F0] underline decoration-white/30 underline-offset-2 hover:text-white cursor-pointer"
                    >
                      {user.lastActiveTenantId}
                    </button>{" "}
                    (seed data, or the user has left the workspace).
                  </p>
                )}
              </div>
            ) : (
              <Table<TenantMembershipResponse>
                rowKey="id"
                size="small"
                pagination={false}
                columns={membershipColumns}
                dataSource={memberships}
              />
            )}
          </section>

          {/* Recent Admin Audit Logs on this User */}
          {isSuperAdmin && (
            <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5">
              <div className="mb-3 flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <History className="h-4 w-4 text-[#8B93A1]" />
                  <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
                    Admin log for this account
                  </h2>
                </div>
              </div>

              {recentAudits.length === 0 ? (
                <div className="rounded-lg border border-white/[0.06] bg-white/[0.015] p-4 text-xs text-[#8B93A1]">
                  No admin actions recorded on this account yet.
                </div>
              ) : (
                <div className="divide-y divide-white/[0.06] rounded-lg border border-white/[0.06]">
                  {recentAudits.map((item) => (
                    <div
                      key={item.id}
                      className="flex flex-wrap items-start justify-between gap-2 px-3.5 py-2.5 text-xs"
                    >
                      <div>
                        <div className="font-medium text-[#E2E7F0]">
                          {AUDIT_ACTION_LABELS[item.action] ?? item.action}
                        </div>
                        <div className="mt-0.5 text-[11px] text-[#8B93A1]">
                          By <span className="text-[#C8CFD9]">{item.actorEmail ?? "System"}</span>
                          {item.reason ? ` · Reason: "${item.reason}"` : ""}
                        </div>
                      </div>
                      <span className="text-[11px] text-[#7D8594] tabular-nums">
                        {formatDate(item.createdAt)}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </section>
          )}
        </div>

        {/* Right Column: Structured Admin Actions */}
        <div className="space-y-4">
          <section className="rounded-xl border border-white/[0.08] bg-[#111318] p-5 space-y-4">
            <div>
              <h2 className="text-sm font-semibold text-[#F5F6F8] m-0">
                Account support
              </h2>
              <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                Sign-in support and session security actions
              </p>
            </div>

            <div className="space-y-2.5">
              <div>
                <button
                  type="button"
                  onClick={() => setActiveModal("logout")}
                  className="flex h-9 w-full items-center justify-between rounded-lg border border-white/[0.12] bg-white/[0.03] px-3.5 text-xs font-medium text-[#E2E7F0] transition-colors hover:border-white/[0.22] hover:bg-white/[0.07] cursor-pointer"
                >
                  <span>Sign out of all devices</span>
                  <LogOut className="h-3.5 w-3.5 text-[#8B93A1]" />
                </button>
              </div>

              <div>
                <button
                  type="button"
                  disabled={!isCustomerAccount || isSuspended}
                  onClick={() => setActiveModal("passwordReset")}
                  className="flex h-9 w-full items-center justify-between rounded-lg border border-white/[0.12] bg-white/[0.03] px-3.5 text-xs font-medium text-[#E2E7F0] transition-colors hover:border-white/[0.22] hover:bg-white/[0.07] disabled:cursor-not-allowed disabled:opacity-45 cursor-pointer"
                >
                  <span>Send password reset code</span>
                  <KeyRound className="h-3.5 w-3.5 text-[#8B93A1]" />
                </button>
                {!isCustomerAccount && (
                  <p className="mt-1 text-[11px] text-[#7D8594] m-0">
                    Only for customer accounts (`USER`).
                  </p>
                )}
                {isCustomerAccount && isSuspended && (
                  <p className="mt-1 text-[11px] text-[#7D8594] m-0">
                    Unsuspend the account before sending a password reset code.
                  </p>
                )}
              </div>
            </div>

            {isSuperAdmin && (
              <>
                <div className="border-t border-white/[0.07] pt-4">
                  <h3 className="text-sm font-semibold text-[#F5F6F8] m-0">
                    Administration &amp; permissions
                  </h3>
                  <p className="mt-0.5 text-[11px] text-[#8B93A1] m-0">
                    SUPER_ADMIN only. Every change is written to the Audit Log
                  </p>
                </div>

                <div className="space-y-2.5">
                  <div>
                    <button
                      type="button"
                      disabled={isSelf || isCustomerAccount}
                      onClick={() => setActiveModal("role")}
                      className="flex h-9 w-full items-center justify-between rounded-lg border border-white/[0.12] bg-white/[0.03] px-3.5 text-xs font-medium text-[#E2E7F0] transition-colors hover:border-white/[0.22] hover:bg-white/[0.07] disabled:cursor-not-allowed disabled:opacity-45 cursor-pointer"
                    >
                      <span>Change system role</span>
                      <Shield className="h-3.5 w-3.5 text-[#8B93A1]" />
                    </button>
                    {isCustomerAccount && (
                      <p className="mt-1 text-[11px] text-[#7D8594] m-0">
                        Customer accounts can't be promoted to admin directly. Use the &ldquo;Create operator account&rdquo; button on the list.
                      </p>
                    )}
                    {isSelf && (
                      <p className="mt-1 text-[11px] text-[#7D8594] m-0">
                        You can't change your own role.
                      </p>
                    )}
                  </div>

                  <div>
                    <button
                      type="button"
                      disabled={isSelf}
                      onClick={() => setActiveModal("status")}
                      className={`flex h-9 w-full items-center justify-between rounded-lg border px-3.5 text-xs font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-45 cursor-pointer ${
                        isSuspended
                          ? "border-emerald-500/35 bg-emerald-500/10 text-emerald-300 hover:bg-emerald-500/20"
                          : "border-rose-500/35 bg-rose-500/10 text-rose-300 hover:bg-rose-500/20"
                      }`}
                    >
                      <span>{isSuspended ? "Unsuspend account" : "Suspend account"}</span>
                      {isSuspended ? (
                        <Unlock className="h-3.5 w-3.5" />
                      ) : (
                        <Lock className="h-3.5 w-3.5" />
                      )}
                    </button>
                  </div>
                </div>
              </>
            )}
          </section>
        </div>
      </div>

      <ChangeSystemRoleModal
        open={activeModal === "role"}
        currentRole={user.systemRole}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(values) =>
          runAction(
            () => adminService.changeSystemRole(user.id, values).then(() => undefined),
            "System role changed",
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "status"}
        title={isSuspended ? "Unsuspend account" : "Suspend account"}
        description={
          isSuspended
            ? "The account will be able to sign in again immediately."
            : "The account is signed out of every device immediately and can't sign in again until it is unsuspended. The user will see a notice that their account has been suspended."
        }
        confirmText={isSuspended ? "Unsuspend" : "Suspend account"}
        danger={!isSuspended}
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () =>
              adminService
                .changeStatus(user.id, { status: isSuspended ? "ACTIVE" : "SUSPENDED", reason })
                .then(() => undefined),
            isSuspended ? "Account unsuspended" : "Account suspended",
          )
        }
      />

      <ReasonConfirmModal
        open={activeModal === "logout"}
        title="Force sign-out"
        description="Sign this account out of every device immediately. The user can still sign in again as usual."
        confirmText="Force sign-out"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(() => adminService.forceLogout(user.id, { reason }), "User signed out")
        }
      />

      <ReasonConfirmModal
        open={activeModal === "passwordReset"}
        title="Send password reset code"
        description={`Sends a 6-digit code to ${user.email}, valid for 10 minutes. The user sets a new password on the "Forgot password" page — you never see the code or the password. Any unused older code stops working.`}
        confirmText="Send code"
        loading={submitting}
        onCancel={closeModal}
        onConfirm={(reason) =>
          runAction(
            () => adminService.sendPasswordReset(user.id, { reason }),
            "Password reset code sent",
          )
        }
      />
    </div>
  );
}
