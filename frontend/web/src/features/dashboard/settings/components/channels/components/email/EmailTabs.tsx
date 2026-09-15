"use client";

export type EmailTabKey = "domains" | "settings" | "templates";

interface EmailTabsProps {
  activeTab: EmailTabKey;
  onTabChange: (tab: EmailTabKey) => void;
}

export function EmailTabs({ activeTab, onTabChange }: EmailTabsProps) {
  const tabs: { key: EmailTabKey; label: string }[] = [
    { key: "domains", label: "Domains & addresses" },
    { key: "settings", label: "Email settings" },
    { key: "templates", label: "Templates" },
  ];

  return (
    <div className="flex items-center gap-6 px-6 pt-3 border-b border-[#30333D]">
      {tabs.map((tab) => {
        const isActive = activeTab === tab.key;
        return (
          <button
            key={tab.key}
            type="button"
            onClick={() => onTabChange(tab.key)}
            className={`relative pb-3 text-sm font-medium transition cursor-pointer select-none ${
              isActive ? "text-white font-semibold" : "text-[#B4B6BF] hover:text-white"
            }`}
          >
            {tab.label}
            {isActive && (
              <span className="absolute bottom-0 left-0 right-0 h-[2px] bg-[#F48A5B] rounded-t-sm" />
            )}
          </button>
        );
      })}
    </div>
  );
}
