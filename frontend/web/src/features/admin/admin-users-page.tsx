"use client";

import { useCallback, useEffect, useState } from "react";
import { usePathname, useRouter, useSearchParams } from "next/navigation";
import { Alert, Input, Select, Table } from "antd";
import type { TableProps } from "antd";
import {
  ArrowRight,
  Check,
  Copy,
  Plus,
  RefreshCw,
  RotateCcw,
  Search,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import { useAdminRole } from "@/hooks/use-admin-role";
import { CreateAdminAccountModal } from "@/components/admin/create-admin-account-modal";
import {
  adminService,
  type AdminUserResponse,
  type AdminUserStatsResponse,
  type SystemRole,
  type UserStatus,
} from "@/services/admin.service";

const PAGE_SIZE = 20;

const STATUS_OPTIONS: { label: string; value: UserStatus }[] = [
  { label: "Active", value: "ACTIVE" },
  { label: "Suspended", value: "SUSPENDED" },
  { label: "Pending verification", value: "PENDING_VERIFICATION" },
];

const STATUS_META: Record<UserStatus, { label: string; dot: string; text: string }> = {
  ACTIVE: { label: "Active", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  SUSPENDED: { label: "Suspended", dot: "bg-rose-400", text: "text-rose-300" },
  PENDING_VERIFICATION: { label: "Pending verification", dot: "bg-amber-400", text: "text-amber-200" },
};

const ROLE_OPTIONS: { label: string; value: SystemRole }[] = [
  { label: "User (USER)", value: "USER" },
  { label: "Support admin (SUPPORT_ADMIN)", value: "SUPPORT_ADMIN" },
  { label: "Super admin (SUPER_ADMIN)", value: "SUPER_ADMIN" },
];

const ROLE_META: Record<SystemRole, { label: string; badgeClass: string }> = {
  SUPER_ADMIN: {
    label: "Super admin",
    badgeClass: "border-amber-400/30 bg-amber-500/10 text-amber-300",
  },
  SUPPORT_ADMIN: {
    label: "Support admin",
    badgeClass: "border-sky-400/30 bg-sky-500/10 text-sky-300",
  },
  USER: {
    label: "User",
    badgeClass: "border-white/[0.1] bg-white/[0.04] text-[#9BA3B2]",
  },
};

function parsePage(raw: string | null): number {
  const n = raw ? Number(raw) : 0;
  return Number.isFinite(n) && n >= 0 ? Math.floor(n) : 0;
}

function getInitials(firstName: string | null, lastName: string | null, email: string): string {
  const full = [firstName, lastName].filter(Boolean).join(" ").trim();
  if (full) {
    const parts = full.split(/\s+/);
    return (parts[0][0] + (parts.length > 1 ? parts[parts.length - 1][0] : "")).toUpperCase();
  }
  return email.slice(0, 2).toUpperCase();
}

export function AdminUsersPage() {
  const router = useRouter();
  const pathname = usePathname();
  const searchParams = useSearchParams();
  const { isSuperAdmin } = useAdminRole();
  const [createOpen, setCreateOpen] = useState(false);
  const [copiedId, setCopiedId] = useState<string | null>(null);
  const [failedAvatars, setFailedAvatars] = useState<Record<string, boolean>>({});

  const [query, setQuery] = useState(() => searchParams.get("query") ?? "");
  const [searchInput, setSearchInput] = useState(query);
  const [status, setStatus] = useState<UserStatus | undefined>(
    () => (searchParams.get("status") as UserStatus | null) ?? undefined,
  );
  const [systemRole, setSystemRole] = useState<SystemRole | undefined>(
    () => (searchParams.get("systemRole") as SystemRole | null) ?? undefined,
  );
  const [page, setPage] = useState(() => parsePage(searchParams.get("page")));

  const [data, setData] = useState<AdminUserResponse[]>([]);
  const [total, setTotal] = useState(0);
  const [stats, setStats] = useState<AdminUserStatsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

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
    if (systemRole) params.set("systemRole", systemRole);
    if (page > 0) params.set("page", String(page));
    const qs = params.toString();
    router.replace(`${pathname}${qs ? `?${qs}` : ""}`, { scroll: false });
  }, [query, status, systemRole, page, pathname, router]);

  const loadUsers = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const [result, nextStats] = await Promise.all([
        adminService.listUsers({
          query: query || undefined,
          status,
          systemRole,
          page,
          size: PAGE_SIZE,
        }),
        adminService.getUserStats().catch(() => null),
      ]);
      setData(result.content);
      setTotal(result.totalElements);
      if (nextStats) setStats(nextStats);
    } catch (err) {
      const message = err instanceof ApiError ? err.message : "Couldn't load the user list";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, status, systemRole, page]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadUsers(), 0);
    return () => window.clearTimeout(timer);
  }, [loadUsers]);

  const hasFilters = Boolean(searchInput || query || status || systemRole);

  const resetFilters = () => {
    setSearchInput("");
    setQuery("");
    setStatus(undefined);
    setSystemRole(undefined);
    setPage(0);
  };

  const copyEmail = async (e: React.MouseEvent, id: string, email: string) => {
    e.stopPropagation();
    try {
      await navigator.clipboard.writeText(email);
      setCopiedId(id);
      toast.success("Email copied");
      setTimeout(() => setCopiedId((prev) => (prev === id ? null : prev)), 1500);
    } catch {
      toast.error("Couldn't copy email");
    }
  };

  const columns: TableProps<AdminUserResponse>["columns"] = [
    {
      title: "User",
      key: "user",
      render: (_, record) => {
        const fullName = [record.firstName, record.lastName].filter(Boolean).join(" ").trim();
        const initials = getInitials(record.firstName, record.lastName, record.email);
        const showAvatar = Boolean(record.avatarUrl && !failedAvatars[record.id]);
        return (
          <div className="flex items-center gap-3 py-0.5">
            {showAvatar ? (
              /* eslint-disable-next-line @next/next/no-img-element */
              <img
                src={record.avatarUrl!}
                alt={fullName || record.email}
                onError={() =>
                  setFailedAvatars((prev) => ({ ...prev, [record.id]: true }))
                }
                className="h-8 w-8 shrink-0 rounded-full border border-white/[0.12] object-cover"
              />
            ) : (
              <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full border border-white/[0.1] bg-white/[0.04] text-[11px] font-semibold text-[#D1D7E0]">
                {initials}
              </div>
            )}
            <div className="min-w-0">
              <div className="truncate text-xs font-semibold text-[#F5F6F8]">
                {fullName || record.email.split("@")[0]}
              </div>
              <div className="mt-0.5 flex items-center gap-1.5 text-[11px] text-[#8B93A1]">
                <span className="truncate">{record.email}</span>
                <button
                  type="button"
                  onClick={(e) => void copyEmail(e, record.id, record.email)}
                  title="Copy email"
                  className=" rounded p-0.5 text-[#6E7685] transition-colors hover:bg-white/[0.06] hover:text-[#D1D7E0] cursor-pointer"
                >
                  {copiedId === record.id ? (
                    <Check className="h-3 w-3 text-emerald-400" />
                  ) : (
                    <Copy className="h-3 w-3" />
                  )}
                </button>
              </div>
            </div>
          </div>
        );
      },
    },
    {
      title: "System role",
      dataIndex: "systemRole",
      key: "systemRole",
      width: 170,
      render: (role: SystemRole) => {
        const meta = ROLE_META[role] ?? ROLE_META.USER;
        return (
          <span
            className={`inline-flex items-center whitespace-nowrap rounded-md border px-2 py-0.5 text-[11px] font-medium ${meta.badgeClass}`}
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
      width: 150,
      render: (userStatus: UserStatus) => {
        const meta = STATUS_META[userStatus] ?? STATUS_META.ACTIVE;
        return (
          <span className={`inline-flex items-center gap-1.5 whitespace-nowrap text-xs font-medium ${meta.text}`}>
            <span className={`h-1.5 w-1.5 shrink-0 rounded-full ${meta.dot}`} />
            {meta.label}
          </span>
        );
      },
    },
    {
      title: "Created",
      dataIndex: "createdAt",
      key: "createdAt",
      width: 165,
      render: (createdAt: string | null) => (
        <span className="whitespace-nowrap text-xs text-[#8B93A1] tabular-nums">
          {createdAt ? new Date(createdAt).toLocaleString("vi-VN") : "Not recorded"}
        </span>
      ),
    },
    {
      title: "",
      key: "action",
      width: 100,
      align: "right",
      render: (_, record) => (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            router.push(`/admin/users/${record.id}`);
          }}
          className="inline-flex items-center gap-1 whitespace-nowrap rounded-md px-2 py-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:bg-white/[0.06] hover:text-[#F5F6F8] cursor-pointer"
        >
          <span>Details</span>
          <ArrowRight className="h-3.5 w-3.5 shrink-0" />
        </button>
      ),
    },
  ];

  const adminCount =
    (stats?.byRole?.SUPER_ADMIN ?? 0) + (stats?.byRole?.SUPPORT_ADMIN ?? 0);

  return (
    <div className="space-y-5 pb-8">
      {/* Page Header */}
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-white/[0.07] pb-4">
        <div>
          <h1 className="text-lg font-semibold tracking-tight text-[#F5F6F8] m-0">
            Users
          </h1>
          <p className="mt-1 text-xs text-[#8B93A1] m-0">
            Manage customer accounts and the platform operations team · Total{" "}
            <span className="font-medium text-[#D1D7E0] tabular-nums">
              {stats?.total ?? total}
            </span>{" "}
            accounts
          </p>
        </div>

        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void loadUsers()}
            disabled={loading}
            className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#C8CFD9] transition-colors hover:border-white/[0.2] hover:bg-white/[0.04] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            <span>Refresh</span>
          </button>

          {isSuperAdmin && (
            <button
              type="button"
              onClick={() => setCreateOpen(true)}
              className="inline-flex h-8.5 items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white cursor-pointer"
            >
              <Plus className="h-3.5 w-3.5" />
              <span>Create operator account</span>
            </button>
          )}
        </div>
      </div>

      {createOpen && (
        <CreateAdminAccountModal
          onClose={(created) => {
            setCreateOpen(false);
            if (created) void loadUsers();
          }}
          onViewDetail={(userId) => router.push(`/admin/users/${userId}`)}
        />
      )}

      {/* Quick Summary & Filter Strip */}
      {stats && (
        <div className="grid grid-cols-2 gap-3 sm:grid-cols-4">
          <button
            type="button"
            onClick={resetFilters}
            className={`flex flex-col rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
              !status && !systemRole && !query
                ? "border-white/[0.22] bg-[#151821]"
                : "border-white/[0.07] bg-[#111318] hover:border-white/[0.14]"
            }`}
          >
            <span className="text-[11px] text-[#8B93A1]">Total accounts</span>
            <span className="mt-1 text-lg font-semibold text-[#F5F6F8] tabular-nums">
              {stats.total}
            </span>
            <span className="mt-0.5 text-[11px] text-[#6E7685]">
              {adminCount} operator accounts
            </span>
          </button>

          <button
            type="button"
            onClick={() => {
              setSearchInput("");
              setQuery("");
              setStatus("ACTIVE");
              setSystemRole(undefined);
              setPage(0);
            }}
            className={`flex flex-col rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
              status === "ACTIVE" && !systemRole && !query
                ? "border-emerald-400/35 bg-emerald-500/[0.07]"
                : "border-white/[0.07] bg-[#111318] hover:border-white/[0.14]"
            }`}
          >
            <span className="text-[11px] text-[#8B93A1]">Active</span>
            <span className="mt-1 text-lg font-semibold text-emerald-300 tabular-nums">
              {stats.byStatus?.ACTIVE ?? 0}
            </span>
            <span className="mt-0.5 text-[11px] text-[#6E7685]">Click to filter</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setSearchInput("");
              setQuery("");
              setStatus("PENDING_VERIFICATION");
              setSystemRole(undefined);
              setPage(0);
            }}
            className={`flex flex-col rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
              status === "PENDING_VERIFICATION" && !systemRole && !query
                ? "border-amber-400/35 bg-amber-500/[0.07]"
                : "border-white/[0.07] bg-[#111318] hover:border-white/[0.14]"
            }`}
          >
            <span className="text-[11px] text-[#8B93A1]">Pending verification</span>
            <span className="mt-1 text-lg font-semibold text-amber-200 tabular-nums">
              {stats.byStatus?.PENDING_VERIFICATION ?? 0}
            </span>
            <span className="mt-0.5 text-[11px] text-[#6E7685]">Email not verified</span>
          </button>

          <button
            type="button"
            onClick={() => {
              setSearchInput("");
              setQuery("");
              setStatus("SUSPENDED");
              setSystemRole(undefined);
              setPage(0);
            }}
            className={`flex flex-col rounded-xl border p-3.5 text-left transition-colors cursor-pointer ${
              status === "SUSPENDED" && !systemRole && !query
                ? "border-rose-400/35 bg-rose-500/[0.07]"
                : "border-white/[0.07] bg-[#111318] hover:border-white/[0.14]"
            }`}
          >
            <span className="text-[11px] text-[#8B93A1]">Suspended</span>
            <span className="mt-1 text-lg font-semibold text-rose-300 tabular-nums">
              {stats.byStatus?.SUSPENDED ?? 0}
            </span>
            <span className="mt-0.5 text-[11px] text-[#6E7685]">Access paused</span>
          </button>
        </div>
      )}

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-[#111318] p-3.5">
        <div className="flex flex-1 flex-wrap items-center gap-2.5">
          <div className="relative w-full sm:w-72">
            <Search className="pointer-events-none absolute left-3 top-1/2 z-10 h-3.5 w-3.5 -translate-y-1/2 text-[#6E7685]" />
            <Input
              placeholder="Search by email or full name..."
              value={searchInput}
              onChange={(e) => setSearchInput(e.target.value)}
              allowClear
              style={{ paddingLeft: 30 }}
            />
          </div>
          <Select
            placeholder="Status"
            allowClear
            value={status}
            onChange={(value) => {
              setStatus(value);
              setPage(0);
            }}
            options={STATUS_OPTIONS}
            className="w-full sm:w-44"
          />
          <Select
            placeholder="System role"
            allowClear
            value={systemRole}
            onChange={(value) => {
              setSystemRole(value);
              setPage(0);
            }}
            options={ROLE_OPTIONS}
            className="w-full sm:w-56"
          />
        </div>

        {hasFilters && (
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-white/[0.03] px-2.5 text-xs font-medium text-[#9BA3B2] transition-colors hover:bg-white/[0.07] hover:text-[#F5F6F8] cursor-pointer"
          >
            <RotateCcw className="h-3 w-3" />
            <span>Clear filters</span>
          </button>
        )}
      </div>

      {/* Table */}
      {loadError ? (
        <Alert
          type="error"
          title="Couldn't load the user list"
          description={loadError}
          showIcon
        />
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <Table<AdminUserResponse>
            rowKey="id"
            loading={loading}
            columns={columns}
            dataSource={data}
            locale={{ emptyText: "No users match the filters" }}
            onRow={(record) => ({
              onClick: () => router.push(`/admin/users/${record.id}`),
              className: "cursor-pointer transition-colors hover:bg-white/[0.02]",
            })}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              total,
              showSizeChanger: false,
              onChange: (newPage) => setPage(newPage - 1),
            }}
          />
        </div>
      )}
    </div>
  );
}
