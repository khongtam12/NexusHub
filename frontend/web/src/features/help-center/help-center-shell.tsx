"use client";

import { useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { SearchOutlined } from "@ant-design/icons";
import { knowledgePublicService, type PublicHelpCenterSettings } from "@/services/knowledge-public.service";

const HERO_CLASS = "bg-slate-950 text-white";

const DEFAULT_SETTINGS: PublicHelpCenterSettings = {
  siteName: "Help Center",
  tagline: "Browse articles and guides.",
};

interface HelpCenterShellProps {
  tenantId: string;
  children: ReactNode;
  showHeadline?: boolean;
  searchValue?: string;
  onSearchChange?: (value: string) => void;
}

export function HelpCenterShell({
  tenantId,
  children,
  showHeadline = false,
  searchValue,
  onSearchChange,
}: HelpCenterShellProps) {
  const router = useRouter();
  const [settings, setSettings] = useState<PublicHelpCenterSettings>(DEFAULT_SETTINGS);
  const [localSearch, setLocalSearch] = useState(searchValue ?? "");

  useEffect(() => {
    knowledgePublicService
      .getSettings(tenantId)
      .then(setSettings)
      .catch(() => {
      });
  }, [tenantId]);

  const isControlled = typeof onSearchChange === "function";
  const value = isControlled ? searchValue ?? "" : localSearch;

  const handleChange = (next: string) => {
    if (isControlled) {
      onSearchChange!(next);
      return;
    }
    setLocalSearch(next);
  };

  const handleSubmit = () => {
    if (isControlled) return;
    const term = localSearch.trim();
    router.push(term ? `/help/${tenantId}?q=${encodeURIComponent(term)}` : `/help/${tenantId}`);
  };

  return (
    <div className="flex min-h-screen flex-col bg-white">
      <header className={HERO_CLASS}>
        <div className="mx-auto w-full max-w-5xl px-4 pb-10 pt-6 sm:px-6 lg:px-8">
          <Link href={`/help/${tenantId}`} className="text-sm font-semibold tracking-tight hover:opacity-80">
            {settings.siteName}
          </Link>

          {showHeadline && settings.tagline && (
            <h1 className="mx-auto mt-10 max-w-2xl text-center text-3xl font-semibold tracking-tight sm:text-4xl">
              {settings.tagline}
            </h1>
          )}

          <div className={showHeadline ? "mx-auto mt-8 max-w-xl" : "mt-6"}>
            <div className="flex items-center gap-3 rounded-2xl bg-white/10 px-5 py-3.5 transition focus-within:bg-white/15">
              <SearchOutlined className="text-white/60" />
              <input
                type="search"
                value={value}
                onChange={(e) => handleChange(e.target.value)}
                onKeyDown={(e) => {
                  if (e.key === "Enter") handleSubmit();
                }}
                placeholder="Search for articles…"
                aria-label="Search for articles"
                className="w-full bg-transparent text-base text-white placeholder:text-white/60 focus:outline-none"
              />
            </div>
          </div>
        </div>
      </header>

      <main className="flex-1">{children}</main>

      <footer className="py-10 text-center text-sm text-slate-400">{settings.siteName}</footer>
    </div>
  );
}
