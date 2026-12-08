"use client";

import { useEffect, useState } from "react";
import { AlertTriangle, X } from "lucide-react";
import {
  announcementService,
  type ActiveAnnouncement,
} from "@/services/announcement.service";

const DISMISSED_CRITICAL_KEY = "nh_dismissed_critical_banners";

function readDismissedIds(): string[] {
  try {
    const raw = sessionStorage.getItem(DISMISSED_CRITICAL_KEY);
    return raw ? (JSON.parse(raw) as string[]) : [];
  } catch {
    return [];
  }
}

/**
 * Compact top banner inside DashboardShell exclusively for CRITICAL system announcements.
 * INFO and WARNING announcements are surfaced inside SystemAnnouncementBell to keep
 * the workspace uncluttered.
 */
export function SystemAnnouncementBanner() {
  const [announcements, setAnnouncements] = useState<ActiveAnnouncement[]>([]);
  const [dismissedIds, setDismissedIds] = useState<string[]>([]);

  useEffect(() => {
    let cancelled = false;
    const initTimer = window.setTimeout(() => {
      setDismissedIds(readDismissedIds());
    }, 0);

    announcementService
      .getActiveAnnouncements()
      .then((items) => {
        if (!cancelled) {
          setAnnouncements(items.filter((item) => item.level === "CRITICAL"));
        }
      })
      .catch(() => undefined);

    return () => {
      cancelled = true;
      window.clearTimeout(initTimer);
    };
  }, []);

  const handleDismiss = (id: string) => {
    setDismissedIds((prev) => {
      const next = prev.includes(id) ? prev : [...prev, id];
      try {
        sessionStorage.setItem(DISMISSED_CRITICAL_KEY, JSON.stringify(next));
      } catch {
        // Ignore storage errors
      }
      return next;
    });
  };

  const visible = announcements.filter((item) => !dismissedIds.includes(item.id));
  if (!visible.length) return null;

  return (
    <div className="flex w-full shrink-0 flex-col gap-1.5">
      {visible.map((item) => (
        <div
          key={item.id}
          role="alert"
          className="flex items-center justify-between gap-3 rounded-xl border border-rose-500/35 bg-rose-500/[0.1] px-4 py-2 text-xs text-rose-100"
        >
          <div className="flex min-w-0 items-center gap-2.5">
            <AlertTriangle className="h-4 w-4 shrink-0 text-rose-400" />
            <div className="min-w-0 truncate">
              <span className="font-semibold text-white">{item.title}</span>
              {item.content && (
                <span className="ml-2 text-rose-200/90">— {item.content}</span>
              )}
            </div>
          </div>

          <button
            type="button"
            onClick={() => handleDismiss(item.id)}
            title="Hide for now (you can still see it from the bell icon)"
            className="shrink-0 rounded-md p-1 text-rose-200/80 transition hover:bg-rose-500/20 hover:text-white"
          >
            <X className="h-3.5 w-3.5" />
          </button>
        </div>
      ))}
    </div>
  );
}
