"use client";

import { useMemo } from "react";
import { usePathname, useRouter } from "next/navigation";

const NAV_ITEMS = [
  { label: "Inbox", href: "/dashboard/inbox" },
  { label: "AI Agent", href: "/dashboard/ai-agent" },
  { label: "Knowledge", href: "/dashboard/knowledge" },
  { label: "Reports", href: "/dashboard/reports" },
  { label: "Outbound", href: "/dashboard/outbound" },
  { label: "Contacts", href: "/dashboard/contacts" },
];

const SETTINGS_ITEMS = [
  { label: "Search", href: "/dashboard/search" },
  { label: "Settings", href: "/dashboard/settings" },
  { label: "Profile", href: "/dashboard/profile" },
];

function NavLink({
  label,
  href,
  active,
  onClick,
}: {
  label: string;
  href: string;
  active: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      className={[
        "w-full flex items-center gap-3 px-3 py-2 rounded-lg text-sm transition-colors",
        active
          ? "bg-white/10 text-white"
          : "text-slate-300 hover:bg-white/5 hover:text-white",
      ].join(" ")}
      aria-current={active ? "page" : undefined}
    >
      <span
        className={[
          "inline-flex h-2 w-2 rounded-full",
          active ? "bg-cyan-400" : "bg-slate-500",
        ].join(" ")}
      />
      <span className="truncate">{label}</span>
    </button>
  );
}

export default function Sidebar() {
  const pathname = usePathname();
  const router = useRouter();

  const isActive = useMemo(() => {
    return (href: string) => {
      if (!href) return false;
      // allow /dashboard match
      if (href === "/dashboard") return pathname === "/dashboard";
      return pathname === href || pathname.startsWith(href + "/");
    };
  }, [pathname]);

  return (
    <aside
      className="fixed left-0 top-0 h-screen w-[260px] bg-[#111827] border-r border-white/10"
      aria-label="Sidebar"
    >
      <div className="h-full flex flex-col">
        <div className="px-5 py-5">
          <div className="text-white font-semibold text-lg tracking-tight">
            AI Helpdesk
          </div>
          <div className="text-slate-400 text-xs mt-1">
            Intercom-style UI
          </div>
        </div>

        <div className="px-3 pb-4">
          <div className="text-slate-400 text-[11px] uppercase px-3 mb-2">
            Workspace
          </div>
          <div className="space-y-1">
            {NAV_ITEMS.map((item) => (
              <NavLink
                key={item.href}
                label={item.label}
                href={item.href}
                active={isActive(item.href)}
                onClick={() => router.push(item.href)}
              />
            ))}
          </div>
        </div>

        <div className="mt-auto px-3 pb-5">
          <div className="text-slate-400 text-[11px] uppercase px-3 mb-2">
            Settings
          </div>
          <div className="space-y-1">
            {SETTINGS_ITEMS.map((item) => (
              <NavLink
                key={item.href}
                label={item.label}
                href={item.href}
                active={isActive(item.href)}
                onClick={() => router.push(item.href)}
              />
            ))}
          </div>
        </div>
      </div>
    </aside>
  );
}

