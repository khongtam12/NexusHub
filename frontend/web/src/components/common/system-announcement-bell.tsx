"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { BellOutlined } from "@ant-design/icons";
import {
  announcementService,
  type ActiveAnnouncement,
} from "@/services/announcement.service";

const READ_STORAGE_KEY = "nh_read_system_announcements";

const LEVEL_META: Record<
  ActiveAnnouncement["level"],
  { label: string; dot: string; badge: string }
> = {
  INFO: {
    label: "Thông tin",
    dot: "bg-sky-400",
    badge: "border-sky-400/25 bg-sky-500/10 text-sky-300",
  },
  WARNING: {
    label: "Cảnh báo",
    dot: "bg-amber-400",
    badge: "border-amber-400/30 bg-amber-500/10 text-amber-200",
  },
  CRITICAL: {
    label: "Khẩn cấp",
    dot: "bg-rose-400",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
};

function readStoredIds(): string[] {
  try {
    const raw = localStorage.getItem(READ_STORAGE_KEY);
    return raw ? (JSON.parse(raw) as string[]) : [];
  } catch {
    return [];
  }
}

function formatDateTime(value?: string): string {
  if (!value) return "";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN", {
    day: "2-digit",
    month: "2-digit",
    hour: "2-digit",
    minute: "2-digit",
    hour12: false,
  });
}

export function SystemAnnouncementBell({
  placement = "rail",
}: {
  placement?: "rail" | "mobile";
}) {
  const [open, setOpen] = useState(false);
  const [items, setItems] = useState<ActiveAnnouncement[]>([]);
  const [readIds, setReadIds] = useState<string[]>([]);
  const [expandedIds, setExpandedIds] = useState<Record<string, boolean>>({});
  const containerRef = useRef<HTMLDivElement>(null);

  const loadAnnouncements = useCallback(async () => {
    try {
      const data = await announcementService.getActiveAnnouncements();
      setItems(data);
    } catch {
      // Silent fail — never interrupt workspace usage
    }
  }, []);

  useEffect(() => {
    const initTimer = window.setTimeout(() => {
      setReadIds(readStoredIds());
      void loadAnnouncements();
    }, 0);

    const interval = window.setInterval(() => {
      void loadAnnouncements();
    }, 5 * 60 * 1000);

    return () => {
      window.clearTimeout(initTimer);
      window.clearInterval(interval);
    };
  }, [loadAnnouncements]);

  useEffect(() => {
    if (!open) return;
    const handleClickOutside = (event: MouseEvent) => {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    const handleKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", handleClickOutside);
    document.addEventListener("keydown", handleKeyDown);
    return () => {
      document.removeEventListener("mousedown", handleClickOutside);
      document.removeEventListener("keydown", handleKeyDown);
    };
  }, [open]);

  const unreadCount = items.filter((item) => !readIds.includes(item.id)).length;
  const hasCriticalUnread = items.some(
    (item) => item.level === "CRITICAL" && !readIds.includes(item.id),
  );

  const handleToggle = () => {
    setOpen((prev) => {
      const next = !prev;
      if (next) {
        void loadAnnouncements();
        if (items.length > 0) {
          const merged = Array.from(new Set([...readIds, ...items.map((i) => i.id)]));
          setReadIds(merged);
          try {
            localStorage.setItem(READ_STORAGE_KEY, JSON.stringify(merged));
          } catch {
            // Ignore storage errors
          }
        }
      }
      return next;
    });
  };

  const popoverPosition =
    placement === "mobile"
      ? "top-11 right-0"
      : "bottom-0 left-12";

  return (
    <div ref={containerRef} className="relative">
      <button
        type="button"
        onClick={handleToggle}
        title="Thông báo hệ thống"
        aria-label="Thông báo hệ thống"
        aria-expanded={open}
        className={[
          "relative flex items-center justify-center rounded-2xl transition",
          placement === "mobile" ? "h-8 w-8" : "h-10 w-10",
          open
            ? "bg-white/12 text-white shadow-[0_0_0_1px_rgba(255,255,255,0.08)]"
            : "text-slate-400 hover:bg-white/8 hover:text-white",
        ].join(" ")}
      >
        <BellOutlined
          className={
            placement === "mobile"
              ? "text-[15px] leading-none"
              : "text-[17px] leading-none"
          }
          aria-hidden="true"
        />
        {unreadCount > 0 && (
          <span
            className={`absolute right-1.5 top-1.5 flex h-4 min-w-4 items-center justify-center rounded-full px-1 text-[10px] font-semibold leading-none text-white ${
              hasCriticalUnread ? "bg-rose-500" : "bg-sky-500"
            }`}
          >
            {unreadCount > 9 ? "9+" : unreadCount}
          </span>
        )}
      </button>

      {open && (
        <div
          className={`absolute ${popoverPosition} z-[210] w-[340px] max-w-[calc(100vw-2rem)] overflow-hidden rounded-2xl border border-white/10 bg-[#12141a] shadow-[0_24px_60px_rgba(0,0,0,0.75)]`}
        >
          <div className="flex items-center justify-between border-b border-white/[0.08] px-4 py-3">
            <span className="text-xs font-semibold text-[#F5F6F8]">Thông báo hệ thống</span>
            <span className="text-[11px] text-[#6B7280]">{items.length} đang hiệu lực</span>
          </div>

          <div className="max-h-80 overflow-y-auto divide-y divide-white/[0.06]">
            {items.length === 0 ? (
              <div className="px-4 py-8 text-center text-xs text-[#6B7280]">
                Hiện không có thông báo hệ thống nào.
              </div>
            ) : (
              items.map((item) => {
                const meta = LEVEL_META[item.level] ?? LEVEL_META.INFO;
                const isLong =
                  item.content.length > 130 || item.content.split("\n").length > 3;
                const isExpanded = Boolean(expandedIds[item.id]);
                return (
                  <div key={item.id} className="px-4 py-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span
                        className={`inline-flex items-center gap-1.5 rounded-md border px-1.5 py-0.5 text-[10px] font-medium ${meta.badge}`}
                      >
                        <span className={`h-1.5 w-1.5 rounded-full ${meta.dot}`} />
                        {meta.label}
                      </span>
                      {(item.startsAt || item.endsAt) && (
                        <span className="text-[10px] tabular-nums text-[#6B7280]">
                          {item.startsAt ? formatDateTime(item.startsAt) : "Bây giờ"}
                          {item.endsAt ? ` → ${formatDateTime(item.endsAt)}` : ""}
                        </span>
                      )}
                    </div>
                    <div className="mt-1.5 text-xs font-semibold text-[#F5F6F8]">{item.title}</div>
                    <p
                      className={`mt-1 whitespace-pre-line text-xs leading-relaxed text-[#9BA3B2] ${
                        isLong && !isExpanded ? "line-clamp-3" : ""
                      }`}
                    >
                      {item.content}
                    </p>
                    {isLong && (
                      <button
                        type="button"
                        onClick={() =>
                          setExpandedIds((prev) => ({ ...prev, [item.id]: !prev[item.id] }))
                        }
                        className="mt-1 text-[11px] font-medium text-[#D1D7E0] transition hover:text-white"
                      >
                        {isExpanded ? "Thu gọn" : "Xem thêm"}
                      </button>
                    )}
                  </div>
                );
              })
            )}
          </div>
        </div>
      )}
    </div>
  );
}

