"use client";

import { useState } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { EmailHeader } from "./components/email/EmailHeader";
import { EmailTabs, EmailTabKey } from "./components/email/EmailTabs";
import { EmailDomainsTab } from "./components/email/EmailDomainsTab";
import { EmailSettingsTab } from "./components/email/emailsettings/EmailSettingsTab";
import { EmailTemplatesPanel } from "./components/email/templates";

export function EmailSettings() {
  const [activeTab, setActiveTab] = useState<EmailTabKey>("domains");
  const user = useAuthStore((s) => s.user);
  const tenantId = user?.lastActiveTenantId ?? "";

  return (
    <div className="h-full flex flex-col bg-[#111319] p-2 md:p-2.5 font-sans overflow-hidden">
      {/* Main Container */}
      <div className="flex flex-col h-full bg-[#191B24] border border-[#30333D] rounded-[14px] overflow-hidden text-[#B8BBC5] shadow-none selection:bg-[#F48A5B]/30 selection:text-white">
        {/* Sticky Header & Tab Navigation */}
        <div className="shrink-0 bg-[#191B24] sticky top-0 z-20">
          <EmailHeader />
          <EmailTabs activeTab={activeTab} onTabChange={setActiveTab} />
        </div>

        {/* Tab Content View */}
        <div className="flex-1 overflow-y-auto min-h-0 flex flex-col">
          {activeTab === "domains" && <EmailDomainsTab />}
          {activeTab === "settings" && <EmailSettingsTab />}
          {activeTab === "templates" && (
            <EmailTemplatesPanel
              tenantId={tenantId}
              currentUserId={user?.agentId}
            />
          )}
        </div>
      </div>
    </div>
  );
}
