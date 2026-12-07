"use client";

import { useEffect, useState, type ReactNode } from "react";
import Link from "next/link";
import { useRouter } from "next/navigation";
import { ConfigProvider, theme } from "antd";
import { SearchOutlined } from "@ant-design/icons";
import { knowledgePublicService, type PublicHelpCenterSettings } from "@/services/knowledge-public.service";

/**
 * The Help Center is a light, public page inside an app whose antd theme is dark: start from antd's light
 * theme instead of inheriting the dashboard tokens, so drawers, skeletons and empty states read on white.
 */
const LIGHT_THEME = {
  inherit: false,
  algorithm: theme.defaultAlgorithm,
  token: { colorPrimary: "#0f172a", borderRadius: 10, fontFamily: "var(--app-font-sans)" },
};

const DEFAULT_SETTINGS: PublicHelpCenterSettings = {
  siteName: "Help Center",
  tagline: "Browse articles and guides.",
};

/** `home`: large hero with the tagline and search. `docs`: slim sticky header for collections and articles. */
export type HelpCenterShellVariant = "home" | "docs";

interface HelpCenterShellProps {
  tenantId: string;
  children: ReactNode;
  variant?: HelpCenterShellVariant;
  searchValue?: string;
  onSearchChange?: (value: string) => void;
}

export function HelpCenterShell({
  tenantId,
  children,
  variant = "docs",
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

  const searchInput = (tone: "dark" | "light") => (
    <div
      className={
        tone === "dark"
          ? "flex items-center gap-3 rounded-2xl bg-white/10 px-5 py-3.5 transition focus-within:bg-white/15"
          : "flex items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 py-2 transition focus-within:border-slate-400 focus-within:bg-white"
      }
    >
      <SearchOutlined className={tone === "dark" ? "text-white/60!" : "text-slate-400!"} />
      <input
        type="search"
        value={value}
        onChange={(e) => handleChange(e.target.value)}
        onKeyDown={(e) => {
          if (e.key === "Enter") handleSubmit();
        }}
        placeholder="Search for articles…"
        aria-label="Search for articles"
        className={
          tone === "dark"
            ? "w-full bg-transparent text-base text-white placeholder:text-white/60 focus:outline-none"
            : "w-full bg-transparent text-sm text-slate-900 placeholder:text-slate-400 focus:outline-none"
        }
      />
    </div>
  );

  return (
    <ConfigProvider theme={LIGHT_THEME}>
      <div className="flex min-h-screen flex-col bg-white text-slate-900">
        <a
          href="#help-main"
          className="sr-only focus:not-sr-only focus:fixed focus:left-4 focus:top-4 focus:z-50 focus:rounded-md focus:bg-white focus:px-4 focus:py-2 focus:text-sm focus:font-medium focus:text-slate-950 focus:shadow-lg"
        >
          Skip to main content
        </a>

        {variant === "home" ? (
          <header className="bg-slate-950 text-white">
            <div className="mx-auto w-full max-w-5xl px-4 pb-12 pt-6 sm:px-6 lg:px-8">
              <Link href={`/help/${tenantId}`} className="text-sm font-semibold tracking-tight hover:opacity-80">
                {settings.siteName}
              </Link>
              {settings.tagline && (
                <h1 className="mx-auto mt-10 max-w-2xl text-center text-3xl font-semibold tracking-tight sm:text-4xl">
                  {settings.tagline}
                </h1>
              )}
              <div className="mx-auto mt-8 max-w-xl">{searchInput("dark")}</div>
            </div>
          </header>
        ) : (
          <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur">
            <div className="mx-auto flex w-full max-w-7xl flex-wrap items-center gap-x-6 gap-y-3 px-4 py-3 sm:flex-nowrap sm:px-6 lg:px-8">
              <Link
                href={`/help/${tenantId}`}
                className="shrink-0 text-base font-semibold tracking-tight text-slate-950 hover:opacity-80"
              >
                {settings.siteName}
              </Link>
              <div className="w-full sm:ml-auto sm:max-w-sm">{searchInput("light")}</div>
            </div>
          </header>
        )}

        <main id="help-main" className="flex-1">
          {children}
        </main>

        <footer className="border-t border-slate-100 py-10 text-center text-sm text-slate-400">
          <p className="font-medium text-slate-500">{settings.siteName}</p>
          <p className="mt-1 text-xs">Powered by NexusHub</p>
        </footer>
      </div>
    </ConfigProvider>
  );
}
