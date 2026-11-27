"use client";

import { useState } from "react";
import { Zap, FileText } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";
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
  const [drawerOpen, setDrawerOpen] = useState(false);

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#111319] p-2 md:p-2.5 font-sans">
      <div className="flex h-full flex-col overflow-hidden rounded-[14px] border border-[#30333D] bg-[#191B24] text-[#B8BBC5]">
        {/* Header & Tabs */}
        <div className="shrink-0 border-b border-white/10 px-6 pt-5">
          <div className="mb-4">
            <h1 className="text-lg font-bold tracking-tight text-white">
              Email Rules & Templates
            </h1>
            <p className="mt-1 text-xs text-slate-400">
              Manage automated email reply rules and reusable email templates for your inbox.
            </p>
          </div>
          <div className="flex items-center gap-6">
            <button
              type="button"
              onClick={() => setActiveTab("auto-reply")}
              className={`flex items-center gap-2 border-b-2 pb-3 text-xs font-semibold transition cursor-pointer ${
                activeTab === "auto-reply"
                  ? "border-orange-500 text-white"
                  : "border-transparent text-slate-400 hover:text-slate-200"
              }`}
            >
              <Zap className="h-3.5 w-3.5" />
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
              <FileText className="h-3.5 w-3.5" />
              <span>Email Templates</span>
            </button>
          </div>
        </div>

        {/* Content */}
        <div className="flex-1 min-h-0 overflow-y-auto">
          {activeTab === "auto-reply" ? (
            <div className="p-6">
              <div className="flex flex-wrap items-center justify-between gap-4 rounded-xl border border-white/10 bg-[#12141c] p-5">
                <div className="space-y-1">
                  <div className="flex items-center gap-2 text-sm font-semibold text-white">
                    <Zap className="h-4 w-4 text-orange-400" />
                    <span>Email Auto-reply Rules</span>
                  </div>
                  <p className="max-w-xl text-xs leading-relaxed text-slate-400">
                    Configure triggers, cooldown windows, office-hour conditions, and response templates for incoming customer emails.
                  </p>
                </div>
                <button
                  type="button"
                  onClick={() => setDrawerOpen(true)}
                  className="inline-flex items-center gap-2 rounded-xl bg-orange-500 px-4 py-2 text-xs font-semibold text-white transition hover:bg-orange-400 cursor-pointer"
                >
                  <Zap className="h-3.5 w-3.5" />
                  <span>Manage Auto-reply Rules</span>
                </button>
              </div>
            </div>
          ) : (
            <EmailTemplatesPanel
              tenantId={tenantId}
              currentUserId={user?.agentId}
            />
          )}
        </div>
      </div>

      <AutoReplyDrawer
        open={drawerOpen}
        onClose={() => setDrawerOpen(false)}
        tenantId={tenantId}
        autoReplyEnabled={true}
      />
    </div>
  );
}

