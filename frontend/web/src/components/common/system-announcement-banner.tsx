"use client";

import { useEffect, useState } from "react";
import { Alert } from "antd";
import {
  InfoCircleOutlined,
  WarningOutlined,
  AlertOutlined,
} from "@ant-design/icons";
import {
  announcementService,
  type ActiveAnnouncement,
} from "@/services/announcement.service";

export function SystemAnnouncementBanner() {
  const [announcements, setAnnouncements] = useState<ActiveAnnouncement[]>([]);
  const [dismissedIds, setDismissedIds] = useState<string[]>([]);

  useEffect(() => {
    // Load dismissed IDs from local storage
    try {
      const stored = localStorage.getItem("nh_dismissed_announcements");
      if (stored) {
        setDismissedIds(JSON.parse(stored));
      }
    } catch {
      // Ignore storage errors
    }

    announcementService.getActiveAnnouncements().then((items) => {
      setAnnouncements(items);
    });
  }, []);

  const handleDismiss = (id: string, level: string) => {
    // Only allow dismissing INFO and WARNING. CRITICAL must stay visible.
    if (level === "CRITICAL") return;
    const next = [...dismissedIds, id];
    setDismissedIds(next);
    try {
      localStorage.setItem("nh_dismissed_announcements", JSON.stringify(next));
    } catch {
      // Ignore storage errors
    }
  };

  const visible = announcements.filter((a) => !dismissedIds.includes(a.id));

  if (!visible.length) return null;

  return (
    <div className="flex flex-col gap-1.5 w-full z-50 sticky top-0">
      {visible.map((item) => {
        const isCritical = item.level === "CRITICAL";
        const isWarning = item.level === "WARNING";
        const alertType = isCritical ? "error" : isWarning ? "warning" : "info";
        const icon = isCritical ? (
          <AlertOutlined />
        ) : isWarning ? (
          <WarningOutlined />
        ) : (
          <InfoCircleOutlined />
        );

        return (
          <Alert
            key={item.id}
            type={alertType}
            showIcon
            icon={icon}
            closable={!isCritical}
            onClose={() => handleDismiss(item.id, item.level)}
            message={<span className="font-semibold">{item.title}</span>}
            description={<span className="text-xs">{item.content}</span>}
            className="!border-zinc-800 shadow-md"
          />
        );
      })}
    </div>
  );
}
