"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Empty, Input, Select, Switch, Table } from "antd";
import type { TableProps } from "antd";
import { Pencil, Plus, RefreshCw, RotateCcw, Search, Trash2 } from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ApiError } from "@/services/api";
import {
  adminAnnouncementService,
  type AnnouncementItem,
  type AnnouncementLevel,
  type UpsertAnnouncementRequest,
} from "@/services/admin-announcement.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { AnnouncementFormModal } from "./components/announcement-form-modal";

type LifecycleStatus = "LIVE" | "SCHEDULED" | "EXPIRED" | "INACTIVE";

const LEVEL_META: Record<AnnouncementLevel, { label: string; badge: string; banner: string; dot: string }> = {
  INFO: {
    label: "Info",
    badge: "border-sky-400/25 bg-sky-500/10 text-sky-300",
    banner: "border-sky-500/30 bg-sky-500/[0.08]",
    dot: "bg-sky-400",
  },
  WARNING: {
    label: "Warning",
    badge: "border-amber-400/30 bg-amber-500/10 text-amber-200",
    banner: "border-amber-500/30 bg-amber-500/[0.08]",
    dot: "bg-amber-400",
  },
  CRITICAL: {
    label: "Critical",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
    banner: "border-rose-500/30 bg-rose-500/[0.08]",
    dot: "bg-rose-400",
  },
};

const LIFECYCLE_META: Record<LifecycleStatus, { label: string; dot: string; text: string }> = {
  LIVE: { label: "Live", dot: "bg-emerald-400", text: "text-emerald-300" },
  SCHEDULED: { label: "Scheduled", dot: "bg-sky-400", text: "text-sky-300" },
  EXPIRED: { label: "Expired", dot: "bg-amber-400", text: "text-amber-200" },
  INACTIVE: { label: "Off", dot: "bg-[#6B7280]", text: "text-[#6B7280]" },
};

const LEVEL_OPTIONS: { value: AnnouncementLevel; label: string }[] = [
  { value: "INFO", label: "Info" },
  { value: "WARNING", label: "Warning" },
  { value: "CRITICAL", label: "Critical" },
];

const STATUS_OPTIONS: { value: LifecycleStatus; label: string }[] = [
  { value: "LIVE", label: "Live" },
  { value: "SCHEDULED", label: "Scheduled" },
  { value: "EXPIRED", label: "Expired" },
  { value: "INACTIVE", label: "Off" },
];

function parseUtcMs(value?: string): number | null {
  if (!value) return null;
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const ms = new Date(hasTz ? value : `${value}Z`).getTime();
  return Number.isNaN(ms) ? null : ms;
}

function formatDateTime(value?: string): string {
  const ms = parseUtcMs(value);
  if (ms === null) return "—";
  return new Date(ms).toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    year: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  });
}

function getLifecycleStatus(item: AnnouncementItem, nowMs: number): LifecycleStatus {
  if (!item.active) return "INACTIVE";
  const startMs = parseUtcMs(item.startsAt);
  const endMs = parseUtcMs(item.endsAt);
  if (startMs !== null && nowMs < startMs) return "SCHEDULED";
  if (endMs !== null && nowMs > endMs) return "EXPIRED";
  return "LIVE";
}

export function AdminAnnouncementsPage() {
  const { isSuperAdmin } = useAdminRole();

  const [announcements, setAnnouncements] = useState<AnnouncementItem[]>([]);
  const [loadedAt, setLoadedAt] = useState<number>(0);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);

  const [searchQuery, setSearchQuery] = useState("");
  const [levelFilter, setLevelFilter] = useState<AnnouncementLevel | undefined>(undefined);
  const [statusFilter, setStatusFilter] = useState<LifecycleStatus | undefined>(undefined);

  const [modalOpen, setModalOpen] = useState(false);
  const [editingItem, setEditingItem] = useState<AnnouncementItem | null>(null);
  const [deletingItem, setDeletingItem] = useState<AnnouncementItem | null>(null);
  const [submitting, setSubmitting] = useState(false);

  const fetchAnnouncements = useCallback(async () => {
    try {
      setLoading(true);
      setLoadError(null);
      const data = await adminAnnouncementService.getAll();
      setAnnouncements(data);
      setLoadedAt(Date.now());
    } catch (err) {
      const message =
        err instanceof ApiError ? err.message : "Couldn't load system announcements";
      setLoadError(message);
      toast.error(message);
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    const timer = window.setTimeout(() => void fetchAnnouncements(), 0);
    return () => window.clearTimeout(timer);
  }, [fetchAnnouncements]);

  const handleOpenModal = (item?: AnnouncementItem) => {
    setEditingItem(item ?? null);
    setModalOpen(true);
  };

  const handleToggle = async (item: AnnouncementItem) => {
    try {
      await adminAnnouncementService.toggleActive(item.id);
      toast.success(`Announcement "${item.title}" turned ${item.active ? "off" : "on"}`);
      await fetchAnnouncements();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Couldn't update the announcement status");
    }
  };

  const handleUpsert = async (payload: UpsertAnnouncementRequest) => {
    try {
      setSubmitting(true);
      await adminAnnouncementService.upsert(payload);
      toast.success(editingItem ? "Announcement updated" : "Announcement published");
      setModalOpen(false);
      await fetchAnnouncements();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Couldn't save the announcement");
    } finally {
      setSubmitting(false);
    }
  };

  const handleDeleteConfirm = async (reason: string) => {
    if (!deletingItem) return;
    try {
      setSubmitting(true);
      await adminAnnouncementService.delete(deletingItem.id, reason);
      toast.success("Announcement deleted");
      setDeletingItem(null);
      await fetchAnnouncements();
    } catch (err) {
      toast.error(err instanceof ApiError ? err.message : "Couldn't delete the announcement");
    } finally {
      setSubmitting(false);
    }
  };

  const enriched = useMemo(() => {
    return announcements.map((item) => ({
      ...item,
      lifecycle: getLifecycleStatus(item, loadedAt),
    }));
  }, [announcements, loadedAt]);

  const liveAnnouncements = useMemo(
    () => enriched.filter((a) => a.lifecycle === "LIVE"),
    [enriched],
  );
  const scheduledCount = useMemo(
    () => enriched.filter((a) => a.lifecycle === "SCHEDULED").length,
    [enriched],
  );
  const inactiveOrExpiredCount = useMemo(
    () => enriched.filter((a) => a.lifecycle === "INACTIVE" || a.lifecycle === "EXPIRED").length,
    [enriched],
  );

  const filtered = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return enriched.filter((item) => {
      if (levelFilter && item.level !== levelFilter) return false;
      if (statusFilter && item.lifecycle !== statusFilter) return false;
      if (
        q &&
        !item.title.toLowerCase().includes(q) &&
        !item.content.toLowerCase().includes(q)
      ) {
        return false;
      }
      return true;
    });
  }, [enriched, searchQuery, levelFilter, statusFilter]);

  const hasFilters = Boolean(searchQuery || levelFilter || statusFilter);

  const resetFilters = () => {
    setSearchQuery("");
    setLevelFilter(undefined);
    setStatusFilter(undefined);
  };

  const columns: TableProps<(typeof enriched)[number]>["columns"] = [
    {
      title: "Severity",
      dataIndex: "level",
      key: "level",
      className: "whitespace-nowrap",
      width: 120,
      render: (level: AnnouncementLevel) => {
        const meta = LEVEL_META[level] ?? LEVEL_META.INFO;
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
      title: "Title & message",
      key: "info",
      render: (_: unknown, record) => (
        <div className="min-w-0 max-w-md">
          <div className="truncate text-sm font-medium text-[#F5F6F8]">{record.title}</div>
          <div className="mt-0.5 line-clamp-2 text-xs text-[#9BA3B2]">{record.content}</div>
        </div>
      ),
    },
    {
      title: "Status",
      key: "lifecycle",
      className: "whitespace-nowrap",
      width: 150,
      render: (_: unknown, record) => {
        const meta = LIFECYCLE_META[record.lifecycle];
        return (
          <div className="flex items-center gap-2.5">
            {isSuperAdmin && (
              <Switch
                checked={record.active}
                onChange={() => void handleToggle(record)}
                size="small"
              />
            )}
            <span className={`inline-flex items-center gap-1.5 text-xs ${meta.text}`}>
              <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
              {meta.label}
            </span>
          </div>
        );
      },
    },
    {
      title: "Active period",
      key: "time",
      className: "whitespace-nowrap",
      width: 210,
      render: (_: unknown, record) => {
        if (!record.startsAt && !record.endsAt) {
          return <span className="text-xs text-[#6B7280]">Always shown</span>;
        }
        return (
          <div className="text-xs tabular-nums text-[#9BA3B2]">
            <div>From: {record.startsAt ? formatDateTime(record.startsAt) : "Immediately"}</div>
            <div>To: {record.endsAt ? formatDateTime(record.endsAt) : "No end date"}</div>
          </div>
        );
      },
    },
    {
      title: "Created by",
      dataIndex: "createdBy",
      key: "createdBy",
      className: "whitespace-nowrap",
      width: 165,
      render: (by?: string) => <span className="text-xs text-[#9BA3B2]">{by || "system"}</span>,
    },
    ...(isSuperAdmin
      ? [
          {
            title: "",
            key: "action",
            width: 92,
            align: "right" as const,
            className: "whitespace-nowrap",
            render: (_: unknown, record: (typeof enriched)[number]) => (
              <div className="inline-flex items-center gap-1">
                <button
                  type="button"
                  title="Edit"
                  onClick={() => handleOpenModal(record)}
                  className="rounded-md p-1.5 text-[#9BA3B2] transition hover:bg-white/[0.06] hover:text-[#F5F6F8]"
                >
                  <Pencil className="h-3.5 w-3.5" />
                </button>
                <button
                  type="button"
                  title="Delete announcement"
                  onClick={() => setDeletingItem(record)}
                  className="rounded-md p-1.5 text-[#9BA3B2] transition hover:bg-rose-500/10 hover:text-rose-300"
                >
                  <Trash2 className="h-3.5 w-3.5" />
                </button>
              </div>
            ),
          },
        ]
      : []),
  ];

  return (
    <div className="flex flex-col gap-5">
      {/* Header */}
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div>
          <h1 className="text-xl font-semibold tracking-tight text-[#F5F6F8]">
            System announcements
          </h1>
          <p className="mt-0.5 text-xs text-[#9BA3B2]">
            Manage announcement banners and maintenance windows shown across the system
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={() => void fetchAnnouncements()}
            disabled={loading}
            className="inline-flex items-center gap-1.5 rounded-lg border border-white/[0.1] bg-[#141720] px-3 py-2 text-xs font-medium text-[#D1D7E0] transition hover:bg-white/[0.06] disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </button>

          {isSuperAdmin && (
            <button
              type="button"
              onClick={() => handleOpenModal()}
              className="inline-flex items-center gap-1.5 rounded-lg bg-[#F5F6F8] px-3.5 py-2 text-xs font-semibold text-[#0B0D12] transition hover:bg-white"
            >
              <Plus className="h-3.5 w-3.5" />
              New announcement
            </button>
          )}
        </div>
      </div>

      {/* 4 KPI Cards */}
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <button
          type="button"
          onClick={() => setStatusFilter(undefined)}
          className={`rounded-xl border p-4 text-left transition ${
            !statusFilter
              ? "border-white/[0.22] bg-[#161922]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Total announcements</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-[#F5F6F8]">
            {announcements.length}
          </div>
        </button>

        <button
          type="button"
          onClick={() => setStatusFilter((prev) => (prev === "LIVE" ? undefined : "LIVE"))}
          className={`rounded-xl border p-4 text-left transition ${
            statusFilter === "LIVE"
              ? "border-emerald-500/40 bg-emerald-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Live</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-emerald-400">
            {liveAnnouncements.length}
          </div>
        </button>

        <button
          type="button"
          onClick={() =>
            setStatusFilter((prev) => (prev === "SCHEDULED" ? undefined : "SCHEDULED"))
          }
          className={`rounded-xl border p-4 text-left transition ${
            statusFilter === "SCHEDULED"
              ? "border-sky-400/40 bg-sky-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Scheduled</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-sky-300">
            {scheduledCount}
          </div>
        </button>

        <button
          type="button"
          onClick={() => setStatusFilter((prev) => (prev === "EXPIRED" ? undefined : "EXPIRED"))}
          className={`rounded-xl border p-4 text-left transition ${
            statusFilter === "EXPIRED"
              ? "border-amber-500/40 bg-amber-500/[0.06]"
              : "border-white/[0.08] bg-[#111318] hover:border-white/[0.15]"
          }`}
        >
          <div className="text-xs text-[#9BA3B2]">Off / Expired</div>
          <div className="mt-1.5 text-2xl font-semibold tabular-nums text-[#9BA3B2]">
            {inactiveOrExpiredCount}
          </div>
        </button>
      </div>

      {/* Live Preview of TRULY active banners */}
      {liveAnnouncements.length > 0 && (
        <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
          <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-3.5">
            <div className="flex items-center gap-2">
              <span className="h-2 w-2 rounded-full bg-emerald-400" />
              <h2 className="text-sm font-semibold text-[#F5F6F8]">
                Banners live across the system ({liveAnnouncements.length})
              </h2>
            </div>
          </div>
          <div className="flex flex-col gap-2.5 p-5">
            {liveAnnouncements.map((item) => {
              const meta = LEVEL_META[item.level] ?? LEVEL_META.INFO;
              return (
                <div key={item.id} className={`rounded-lg border px-4 py-3 ${meta.banner}`}>
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <span className={`h-2 w-2 rounded-full ${meta.dot}`} />
                      <span className="text-sm font-semibold text-[#F5F6F8]">{item.title}</span>
                    </div>
                    {(item.startsAt || item.endsAt) && (
                      <span className="text-xs tabular-nums text-[#9BA3B2]">
                        {item.startsAt ? formatDateTime(item.startsAt) : "Now"}
                        {item.endsAt ? ` → ${formatDateTime(item.endsAt)}` : ""}
                      </span>
                    )}
                  </div>
                  <p className="mt-1 text-xs text-[#D1D7E0]">{item.content}</p>
                </div>
              );
            })}
          </div>
        </section>
      )}

      {/* Filter Bar */}
      <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/[0.08] bg-[#111318] p-3.5">
        <div className="flex flex-1 flex-wrap items-center gap-2.5">
          <Input
            prefix={<Search className="h-3.5 w-3.5 text-[#6B7280]" />}
            placeholder="Search by title or message..."
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            allowClear
            className="w-full sm:!w-72"
          />
          <Select
            placeholder="All severities"
            allowClear
            value={levelFilter}
            onChange={setLevelFilter}
            options={LEVEL_OPTIONS}
            className="w-full sm:!w-44"
          />
          <Select
            placeholder="All statuses"
            allowClear
            value={statusFilter}
            onChange={setStatusFilter}
            options={STATUS_OPTIONS}
            className="w-full sm:!w-44"
          />
        </div>

        {hasFilters && (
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

      {/* Table or Error */}
      {loadError ? (
        <Alert
          type="error"
          showIcon
          title="Couldn't load announcements"
          description={loadError}
          action={
            <button
              type="button"
              onClick={() => void fetchAnnouncements()}
              className="rounded-md border border-white/[0.12] bg-white/[0.06] px-2.5 py-1 text-xs font-medium text-[#F5F6F8] hover:bg-white/[0.1]"
            >
              Retry
            </button>
          }
        />
      ) : (
        <div className="overflow-hidden rounded-xl border border-white/[0.08] bg-[#111318]">
          <Table
            rowKey="id"
            loading={loading}
            size="small"
            columns={columns}
            dataSource={filtered}
            scroll={{ x: "max-content" }}
            pagination={{ pageSize: 10, showSizeChanger: false }}
            locale={{
              emptyText: (
                <Empty
                  image={Empty.PRESENTED_IMAGE_SIMPLE}
                  description={
                    <span className="text-xs text-[#6B7280]">
                      {hasFilters
                        ? "No announcements match the filters"
                        : "No system announcements yet"}
                    </span>
                  }
                />
              ),
            }}
          />
        </div>
      )}

      {/* Create / Edit Modal */}
      <AnnouncementFormModal
        open={modalOpen}
        editingItem={editingItem}
        submitting={submitting}
        onCancel={() => setModalOpen(false)}
        onSubmit={handleUpsert}
      />

      {/* Delete Confirmation Modal with Audit Reason */}
      <ReasonConfirmModal
        open={Boolean(deletingItem)}
        title="Delete system announcement"
        description={`You're about to delete the announcement "${deletingItem?.title ?? ""}". The banner will stop showing immediately.`}
        confirmText="Delete announcement"
        danger
        loading={submitting}
        onCancel={() => setDeletingItem(null)}
        onConfirm={handleDeleteConfirm}
      />
    </div>
  );
}
