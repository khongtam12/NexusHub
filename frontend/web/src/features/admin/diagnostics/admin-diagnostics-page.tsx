"use client";

import { useCallback, useEffect, useState } from "react";
import { useRouter } from "next/navigation";
import { Alert, Input, Select, Table } from "antd";
import type { TableProps } from "antd";
import { AlertTriangle, ArrowRight, RefreshCw, RotateCcw, Search } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminGlobalDiagnosticsItem,
  type AdminGlobalDiagnosticsResponse,
  type DiagnosticsConnectionType,
} from "@/services/admin-tenant.service";

const PAGE_SIZE = 20;

const TYPE_OPTIONS: { label: string; value: DiagnosticsConnectionType }[] = [
  { label: "Conversation channel", value: "CHANNEL" },
  { label: "Email mailbox", value: "MAILBOX" },
];

const PROVIDER_LABELS: Record<string, string> = {
  EMAIL: "Email",
  FB_MESSENGER: "Facebook Messenger",
  FACEBOOK: "Facebook Messenger",
  TELEGRAM: "Telegram",
  WEB_WIDGET: "Web Widget",
  ZALO: "Zalo OA",
  ZALO_BOT: "Zalo Bot",
  WHATSAPP: "WhatsApp",
};

const STATUS_META: Record<string, { label: string; dot: string; text: string }> = {
  ACTIVE: { label: "On", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  INACTIVE: { label: "Off", dot: "bg-amber-400", text: "text-amber-200" },
  CONNECTED: { label: "Connected", dot: "bg-emerald-400", text: "text-[#D1D7E0]" },
  DISCONNECTED: { label: "Disconnected", dot: "bg-rose-400", text: "text-rose-300" },
  EXPIRED: { label: "Authorization expired", dot: "bg-rose-400", text: "text-rose-300" },
  ERROR: { label: "Connection error", dot: "bg-rose-400", text: "text-rose-300" },
  PENDING: { label: "Pending", dot: "bg-amber-400", text: "text-amber-200" },
};

function formatDate(value: string | null): string {
  if (!value) return "";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

function formatProvider(provider: string | null): string {
  if (!provider) return "—";
  return PROVIDER_LABELS[provider] ?? provider;
}

export function AdminDiagnosticsPage() {
  const router = useRouter();

  const [searchInput, setSearchInput] = useState("");
  const [query, setQuery] = useState("");
  const [type, setType] = useState<DiagnosticsConnectionType | undefined>(undefined);
  const [provider, setProvider] = useState<string | undefined>(undefined);
  const [issuesOnly, setIssuesOnly] = useState(false);
  const [page, setPage] = useState(0);

  const [response, setResponse] = useState<AdminGlobalDiagnosticsResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [lastUpdated, setLastUpdated] = useState<string | null>(null);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      const trimmed = searchInput.trim();
      setQuery((prev) => (prev === trimmed ? prev : trimmed));
      setPage(0);
    }, 350);
    return () => window.clearTimeout(timer);
  }, [searchInput]);

  const loadData = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const data = await adminTenantService.getGlobalDiagnostics({
        query: query || undefined,
        type,
        provider,
        issuesOnly,
        page,
        size: PAGE_SIZE,
      });
      setResponse(data);
      setLastUpdated(new Date().toLocaleTimeString("vi-VN"));
    } catch (err) {
      const message =
        err instanceof ApiError ? err.message : "Couldn't load connection diagnostics";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, [query, type, provider, issuesOnly, page]);

  useEffect(() => {
    const timer = window.setTimeout(() => void loadData(), 0);
    return () => window.clearTimeout(timer);
  }, [loadData]);

  const resetFilters = () => {
    setSearchInput("");
    setQuery("");
    setType(undefined);
    setProvider(undefined);
    setIssuesOnly(false);
    setPage(0);
  };

  const hasActiveFilters = Boolean(query || type || provider || issuesOnly);

  const providerOptions = (response?.availableProviders ?? []).map((p) => ({
    label: formatProvider(p),
    value: p,
  }));

  const columns: TableProps<AdminGlobalDiagnosticsItem>["columns"] = [
    {
      title: "Workspace",
      dataIndex: "tenantName",
      key: "tenantName",
      className: "whitespace-nowrap",
      render: (val: string) => <span className="text-sm font-medium text-[#F5F6F8]">{val}</span>,
    },
    {
      title: "Type",
      dataIndex: "type",
      key: "type",
      className: "whitespace-nowrap",
      render: (val: DiagnosticsConnectionType) =>
        val === "MAILBOX" ? (
          <span className="inline-flex items-center rounded-md border border-sky-400/25 bg-sky-500/10 px-2 py-0.5 text-xs font-medium text-sky-300">
            Mailbox
          </span>
        ) : (
          <span className="inline-flex items-center rounded-md border border-white/[0.1] bg-white/[0.04] px-2 py-0.5 text-xs font-medium text-[#D1D7E0]">
            Channel
          </span>
        ),
    },
    {
      title: "Name / Address",
      dataIndex: "name",
      key: "name",
      render: (val: string) => <span className="text-sm text-[#E5E7EB]">{val}</span>,
    },
    {
      title: "Protocol / Provider",
      dataIndex: "provider",
      key: "provider",
      className: "whitespace-nowrap",
      render: (val: string) => (
        <span className="text-xs text-[#9BA3B2]">{formatProvider(val)}</span>
      ),
    },
    {
      title: "Status",
      dataIndex: "status",
      key: "status",
      className: "whitespace-nowrap",
      render: (val: string, record) => {
        if (record.issueSeverity === "ERROR") {
          return (
            <span className="inline-flex items-center gap-1.5 text-xs text-rose-300">
              <span className="h-1.5 w-1.5 rounded-full bg-rose-400" />
              {STATUS_META[val]?.label ?? val}
            </span>
          );
        }
        const meta = STATUS_META[val] ?? {
          label: val,
          dot: "bg-amber-400",
          text: "text-amber-200",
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
      title: "Latest warning / error",
      key: "issue",
      render: (_: unknown, record) =>
        record.issueMessage ? (
          <div className="flex flex-col gap-0.5">
            <span
              className={`text-xs font-medium ${
                record.issueSeverity === "WARNING" ? "text-amber-200" : "text-rose-300"
              }`}
            >
              {record.issueMessage}
            </span>
            {record.issueAt && (
              <span className="text-[11px] text-[#6B7280]">{formatDate(record.issueAt)}</span>
            )}
          </div>
        ) : (
          <span className="text-xs text-[#6B7280]">—</span>
        ),
    },
    {
      title: "",
      key: "action",
      width: 112,
      align: "right",
      className: "whitespace-nowrap",
      render: () => (
        <span className="inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition group-hover:text-[#F5F6F8]">
          Xem tenant
          <ArrowRight className="h-3.5 w-3.5" />
        </span>
      ),
    },
  ];

  const totalConnections = response?.totalConnections ?? 0;
  const issueCount = response?.issueCount ?? 0;
  const totalChannels = response?.totalChannels ?? 0;
  const activeChannels = response?.activeChannels ?? 0;
  const totalMailboxes = response?.totalMailboxes ?? 0;
  const connectedMailboxes = response?.connectedMailboxes ?? 0;

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">
            Channel &amp; mailbox diagnostics
          </h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Monitor conversation channel and email mailbox connections for active workspaces
            {lastUpdated ? ` · Updated at ${lastUpdated}` : ""}
          </p>
        </div>

        <button
          type="button"
          onClick={() => void loadData()}
          disabled={loading}
          className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] disabled:opacity-50"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          Refresh
        </button>
      </div>

      {/* 4 Interactive KPI Cards */}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <button
          type="button"
          onClick={() => {
            setType(undefined);
            setIssuesOnly(false);
            setPage(0);
          }}
          className={`rounded-xl border p-4 text-left transition ${
            !type && !issuesOnly
              ? "border-white/[0.22] bg-[#161922]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Total connections</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-[#F5F6F8]">
            {totalConnections.toLocaleString("vi-VN")}
          </div>
        </button>

        <button
          type="button"
          onClick={() => {
            setIssuesOnly((prev) => !prev);
            setType(undefined);
            setPage(0);
          }}
          className={`rounded-xl border p-4 text-left transition ${
            issuesOnly
              ? "border-rose-500/40 bg-rose-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Needs attention / Errors</div>
          <div
            className={`mt-1.5 flex items-center gap-1.5 text-2xl font-semibold tabular-nums ${
              issueCount > 0 ? "text-rose-400" : "text-emerald-400"
            }`}
          >
            {issueCount.toLocaleString("vi-VN")}
            {issueCount > 0 && <AlertTriangle className="h-4 w-4" />}
          </div>
        </button>

        <button
          type="button"
          onClick={() => {
            setType((prev) => (prev === "CHANNEL" ? undefined : "CHANNEL"));
            setIssuesOnly(false);
            setPage(0);
          }}
          className={`rounded-xl border p-4 text-left transition ${
            type === "CHANNEL" && !issuesOnly
              ? "border-white/[0.22] bg-[#161922]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Conversation channels</div>
          <div className="mt-1.5 flex items-baseline gap-1.5 tabular-nums">
            <span className="text-2xl font-semibold text-[#F5F6F8]">
              {activeChannels.toLocaleString("vi-VN")}
            </span>
            <span className="text-xs text-[#6B7280]">
              / {totalChannels.toLocaleString("vi-VN")} on
            </span>
          </div>
        </button>

        <button
          type="button"
          onClick={() => {
            setType((prev) => (prev === "MAILBOX" ? undefined : "MAILBOX"));
            setIssuesOnly(false);
            setPage(0);
          }}
          className={`rounded-xl border p-4 text-left transition ${
            type === "MAILBOX" && !issuesOnly
              ? "border-sky-400/40 bg-sky-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Email mailboxes</div>
          <div className="mt-1.5 flex items-baseline gap-1.5 tabular-nums">
            <span className="text-2xl font-semibold text-[#F5F6F8]">
              {connectedMailboxes.toLocaleString("vi-VN")}
            </span>
            <span className="text-xs text-[#6B7280]">
              / {totalMailboxes.toLocaleString("vi-VN")} connected
            </span>
          </div>
        </button>
      </div>

      {/* Partial failure notice */}
      {response && response.partialFailures > 0 && (
        <Alert
          type="warning"
          showIcon
          title={`${response.partialFailures} workspaces didn't return complete diagnostic data`}
          description="The list below may be incomplete. Click Refresh in a few minutes."
        />
      )}

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-[#111318] p-3.5">
        <div className="flex flex-1 flex-wrap items-center gap-2.5">
          <Input
            prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
            placeholder="Search by workspace, channel name, email..."
            value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)}
            allowClear
            className="w-full sm:!w-72"
          />
          <Select
            placeholder="All types"
            allowClear
            value={type}
            onChange={(val) => {
              setType(val);
              setPage(0);
            }}
            options={TYPE_OPTIONS}
            className="w-full sm:!w-44"
          />
          <Select
            placeholder="All protocols"
            allowClear
            value={provider}
            onChange={(val) => {
              setProvider(val);
              setPage(0);
            }}
            options={providerOptions}
            className="w-full sm:!w-52"
          />
          <button
            type="button"
            onClick={() => {
              setIssuesOnly((prev) => !prev);
              setPage(0);
            }}
            className={`inline-flex h-8 items-center gap-1.5 rounded-lg border px-3 text-xs font-medium transition ${
              issuesOnly
                ? "border-rose-500/40 bg-rose-500/15 text-rose-200"
                : "border-white/[0.1] bg-transparent text-[#9BA3B2] hover:bg-white/[0.05] hover:text-[#D1D7E0]"
            }`}
          >
            <AlertTriangle className="h-3.5 w-3.5" />
            Errors only
          </button>
        </div>

        {hasActiveFilters && (
          <button
            type="button"
            onClick={resetFilters}
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 py-1.5 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.05]"
          >
            <RotateCcw className="h-3.5 w-3.5" />
            Clear filters
          </button>
        )}
      </div>

      {/* Table */}
      {loadError ? (
        <Alert
          type="error"
          showIcon
          title="Couldn't load diagnostics"
          description={loadError}
          action={
            <button
              type="button"
              onClick={() => void loadData()}
              className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
            >
              Retry
            </button>
          }
        />
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <Table<AdminGlobalDiagnosticsItem>
            rowKey={(r) => `${r.type}-${r.id}`}
            loading={loading}
            size="small"
            columns={columns}
            dataSource={response?.items ?? []}
            scroll={{ x: "max-content" }}
            locale={{ emptyText: "No connections match the filters" }}
            rowClassName={(record) =>
              record.hasIssue ? "group cursor-pointer bg-rose-500/[0.04]" : "group cursor-pointer"
            }
            onRow={(record) => ({
              onClick: () => router.push(`/admin/tenants/${record.tenantId}`),
            })}
            pagination={{
              current: page + 1,
              pageSize: PAGE_SIZE,
              total: response?.totalElements ?? 0,
              showSizeChanger: false,
              showTotal: (t, range) => (
                <span className="text-xs text-[#6B7280]">
                  Showing {range[0]}–{range[1]} of {t} connections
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
