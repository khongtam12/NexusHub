"use client";

export type EmailTabKey = "domains" | "settings";

interface EmailTabsProps {
  activeTab: EmailTabKey;
  onTabChange: (tab: EmailTabKey) => void;
}

export function EmailTabs({ activeTab, onTabChange }: EmailTabsProps) {
  const tabs: { key: EmailTabKey; label: string }[] = [
    { key: "domains", label: "Domains & addresses" },
    { key: "settings", label: "Email settings" },
  ];

  return (
    <div className="flex items-center gap-6 border-b border-slate-800/80">
      {tabs.map((tab) => {
        const isActive = activeTab === tab.key;
        return (
          <button
            key={tab.key}
            type="button"
            onClick={() => onTabChange(tab.key)}
            className={`relative pb-3 text-xs font-semibold transition cursor-pointer select-none ${
              isActive ? "text-white" : "text-slate-400 hover:text-slate-200"
            }`}
          >
            {tab.label}
            {isActive && (
              <span className="absolute bottom-0 left-0 right-0 h-[2px] bg-orange-500 rounded-t-sm" />
            )}
          </button>
        );
      })}
    </div>
  );
}
