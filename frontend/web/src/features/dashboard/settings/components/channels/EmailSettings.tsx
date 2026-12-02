"use client";

import { useState } from "react";
import { EmailHeader } from "./components/email/EmailHeader";
import { EmailTabs, EmailTabKey } from "./components/email/EmailTabs";
import { EmailDomainsTab } from "./components/email/EmailDomainsTab";
import { EmailSettingsTab } from "./components/email/emailsettings/EmailSettingsTab";

export function EmailSettings() {
  const [activeTab, setActiveTab] = useState<EmailTabKey>("domains");
  const [connectRequestId, setConnectRequestId] = useState(0);

  const handleConnectClick = () => {
    setActiveTab("domains");
    setConnectRequestId((prev) => prev + 1);
  };

  return (
    <div className="p-8 w-full max-w-6xl space-y-6 text-white">
      <EmailHeader onConnectClick={handleConnectClick} />
      <EmailTabs activeTab={activeTab} onTabChange={setActiveTab} />

      <div>
        {activeTab === "domains" && <EmailDomainsTab connectRequestId={connectRequestId} />}
        {activeTab === "settings" && <EmailSettingsTab />}
      </div>
    </div>
  );
}
