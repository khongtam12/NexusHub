import { WebWidgetSettings } from "@/features/dashboard/settings/components/channels/WebWidgetSettings";
import { TelegramSettings } from "@/features/dashboard/settings/components/channels/TelegramSettings";
import { ZaloBotSettings } from "@/features/dashboard/settings/components/channels/ZaloBotSettings";
import { GeneralSettings } from "@/features/dashboard/settings/components/general-settings";
import { TeammatesSettings } from "@/features/dashboard/settings/components/teammates/teammates-settings";
import { TeamInboxSettings } from "@/features/dashboard/settings/components/inbox/team-inbox-settings";
import { AssignmentsSettings } from "@/features/dashboard/inbox/components/assignments-settings";

import { TagSettings } from "@/features/dashboard/settings/components/data/tag-settings";
import { AttributeDefinitionSettings } from "@/features/dashboard/settings/components/data/attribute-definition-settings";
import { EmailSettings } from "@/features/dashboard/settings/components/channels/EmailSettings";
import { FacebookSettings } from "@/features/dashboard/settings/components/channels/FacebookSettings";
import { InstagramSettings } from "@/features/dashboard/settings/components/channels/InstagramSettings";
import { BrandSettings } from "@/features/dashboard/settings/components/brands/brand-settings";
import { OfficeHoursSettings } from "@/features/dashboard/settings/components/inbox/office-hours-settings";
import { SecuritySettings } from "@/features/dashboard/settings/components/security/security-settings";
import { WorkspaceOwnersSettings } from "@/features/dashboard/settings/components/workspace-owners/workspace-owners-settings";
import { MacrosSettings } from "@/features/dashboard/settings/components/macros/macros-settings";
import { EmailRulesSettings } from "@/features/dashboard/settings/components/inbox/email-rules-settings";
import { SlasSettings } from "@/features/dashboard/settings/components/slas/slas-settings";
import { TicketsSettings } from "@/features/dashboard/settings/components/tickets/tickets-settings";
import { SubscriptionSettings } from "@/features/dashboard/settings/components/subscription/subscription-settings";
import { IntegrationsSettings } from "@/features/dashboard/settings/components/integrations/integrations-settings";
import { SettingsTabGuard } from "@/features/dashboard/settings/components/settings-tab-guard";


interface PageProps {
  searchParams: Promise<{
    tab?: string | string[];
  }>;
}

function normalizeTab(tab: string | string[] | undefined): string {
  if (Array.isArray(tab)) {
    return tab[0] || "general";
  }

  if (typeof tab === "string" && tab.trim()) {
    return tab;
  }

  return "general";
}

export default async function SettingsPage({ searchParams }: PageProps) {
  const resolvedParams = await searchParams;
  const tab = normalizeTab(resolvedParams.tab);
  // URL có ?tab=... hay đang dùng tab mặc định (khi đó guard được phép chuyển sang tab khác).
  const rawTab = Array.isArray(resolvedParams.tab) ? resolvedParams.tab[0] : resolvedParams.tab;
  const explicit = typeof rawTab === "string" && rawTab.trim() !== "";

  return (
    <SettingsTabGuard tab={tab} explicit={explicit}>
      {renderSettingsTab(tab)}
    </SettingsTabGuard>
  );
}

function renderSettingsTab(tab: string) {
  if (tab === "general") {
    return <GeneralSettings />;
  }

  if (tab === "teammates") {
    return <TeammatesSettings />;
  }
  if (tab === "owners") {
    return <WorkspaceOwnersSettings />;
  }
  if (tab === "web-widget") {
    return <WebWidgetSettings />;
  }
  if (tab === "telegram") {
    return <TelegramSettings />;
  }
  if (tab === "zalo-bot") {
    return <ZaloBotSettings />;
  }
  if (tab === "facebook") {
    return <FacebookSettings />;
  }
  if (tab === "instagram") {
    return <InstagramSettings />;
  }
  if (tab === "team-inbox") {
    return <TeamInboxSettings />;
  }
  if (tab === "assignments") {
    return <AssignmentsSettings />;
  }
  if (tab === "macros") {
    return <MacrosSettings />;
  }
  if (tab === "email-rules") {
    return <EmailRulesSettings />;
  }
  if (tab === "slas") {
    return <SlasSettings />;
  }
  if (tab === "tickets") {
    return <TicketsSettings />;
  }

  if (tab === "tags") {
    return <TagSettings />;
  }
  if (tab === "attributes") {
    return <AttributeDefinitionSettings />;
  }
  if (tab === "email") {
    return <EmailSettings />;
  }
  if (tab === "brands") {
    return <BrandSettings />;
  }
  if (tab === "hours") {
    return <OfficeHoursSettings />;
  }
  if (tab === "security") {
    return <SecuritySettings />;
  }
  if (tab === "subscription") {
    return <SubscriptionSettings />;
  }
  if (tab === "integrations") {
    return <IntegrationsSettings />;
  }


  const tabTitle = tab
    .replace("-", " ")
    .replace(/\b\w/g, (char) => char.toUpperCase());

  return (
    <div className="flex-1 flex flex-col items-center justify-center p-8 bg-[#090a0d] text-center select-none">
      <div className="max-w-md space-y-4">
        <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-xl bg-orange-500/10 text-orange-400">
          <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" className="h-6 w-6">
            <circle cx="12" cy="12" r="10" />
            <line x1="12" y1="16" x2="12" y2="12" />
            <line x1="12" y1="8" x2="12.01" y2="8" />
          </svg>
        </div>
        <h2 className="text-[15px] font-bold text-white tracking-wider">
          {tabTitle} Settings
        </h2>
        <p className="text-xs text-slate-400 leading-relaxed">
          The <span className="font-semibold text-slate-200">{tabTitle}</span> configurations panel is currently under construction. Let us know if you need this feature!
        </p>
      </div>
    </div>
  );
}
