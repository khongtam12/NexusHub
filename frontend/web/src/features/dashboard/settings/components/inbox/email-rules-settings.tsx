"use client";

import { useEffect, useState } from "react";
import { ThunderboltOutlined, FileTextOutlined } from "@ant-design/icons";
import { useAuthStore } from "@/stores/auth-store";
import { channelSettingsService } from "@/services/channel-settings.service";
import { AutoReplyDrawer } from "../channels/components/email/emailsettings/auto-reply";
import { EmailTemplatesPanel } from "../channels/components/email/templates";

type RulesSubTab = "auto-reply" | "templates";

export function EmailRulesSettings() {
  const user = useAuthStore((s) => s.user);
  const tenantId =
    user?.lastActiveTenantId ||
    (typeof window !== "undefined"
      ? localStorage.getItem("activeWorkspaceId") || ""
      : "");
  const [activeTab, setActiveTab] = useState<RulesSubTab>("auto-reply");
  const [autoReplyEnabled, setAutoReplyEnabled] = useState(true);

  useEffect(() => {
    if (!tenantId) return;
    let active = true;
    channelSettingsService
      .getSettings(tenantId, "EMAIL")
      .then((res) => {
        if (active) {
          setAutoReplyEnabled(Boolean(res.settings?.autoReplyEnabled));
        }
      })
      .catch(() => {
        // Keep default if settings fetch fails.
      });
    return () => {
      active = false;
    };
  }, [tenantId]);

  return (
    <div className="p-8 w-full max-w-6xl space-y-6 text-white">
      {/* Header & Tabs */}
      <div className="space-y-4">
        <div>
          <h2 className="text-xl font-bold tracking-tight text-white">
            Email Rules &amp; Templates
          </h2>
          <p className="mt-1 text-xs text-slate-400">
            Manage automated email reply rules and reusable email templates for your inbox.
          </p>
        </div>
        <div className="flex items-center gap-6 border-b border-slate-800/80">
          <button
            type="button"
            onClick={() => setActiveTab("auto-reply")}
            className={`flex items-center gap-2 border-b-2 pb-3 text-xs font-semibold transition cursor-pointer ${
              activeTab === "auto-reply"
                ? "border-orange-500 text-white"
                : "border-transparent text-slate-400 hover:text-slate-200"
            }`}
          >
            <ThunderboltOutlined className="text-[13px]" />
            <span>Auto-reply Rules</span>
          </button>
          <button
            type="button"
            onClick={() => setActiveTab("templates")}
            className={`flex items-center gap-2 border-b-2 pb-3 text-xs font-semibold transition cursor-pointer ${
              activeTab === "templates"
                ? "border-orange-500 text-white"
                : "border-transparent text-slate-400 hover:text-slate-200"
            }`}
          >
            <FileTextOutlined className="text-[13px]" />
            <span>Email Templates</span>
          </button>
        </div>
      </div>

      {/* Content */}
      <div>
        {activeTab === "auto-reply" ? (
          <AutoReplyDrawer
            open
            inline
            onClose={() => {}}
            tenantId={tenantId}
            autoReplyEnabled={autoReplyEnabled}
          />
        ) : (
          <div className="rounded-2xl border border-slate-800/80 bg-[#14151b] overflow-hidden">
            <EmailTemplatesPanel
              tenantId={tenantId}
              currentUserId={user?.agentId}
            />
          </div>
        )}
      </div>
    </div>
  );
}

