"use client";

import { useState } from "react";
import { EmailHeader } from "./components/email/EmailHeader";
import { EmailTabs, EmailTabKey } from "./components/email/EmailTabs";
import { EmailDomainsTab } from "./components/email/EmailDomainsTab";
import { EmailSettingsTab } from "./components/email/EmailSettingsTab";

export function EmailSettings() {
  const [activeTab, setActiveTab] = useState<EmailTabKey>("domains");

  return (
    <div className="min-h-screen bg-[#111319] p-2 md:p-2.5 font-sans">
      {/* Main Container */}
      <div className="flex flex-col min-h-[calc(100vh-20px)] bg-[#191B24] border border-[#30333D] rounded-[14px] overflow-hidden text-[#B8BBC5] shadow-none selection:bg-[#F48A5B]/30 selection:text-white">
        {/* Header */}
        <EmailHeader />

        {/* Tab Navigation */}
        <EmailTabs activeTab={activeTab} onTabChange={setActiveTab} />

        {/* Tab Content View */}
        <div className="flex-1 overflow-y-auto">
          {activeTab === "domains" ? <EmailDomainsTab /> : <EmailSettingsTab />}
        </div>
      </div>
    </div>
  );
}
