"use client";

import { useEffect, useRef, useState, type ReactNode } from "react";
import Link from "next/link";
import { ConfigProvider, theme } from "antd";
import { SearchOutlined } from "@ant-design/icons";
import { knowledgePublicService, type PublicHelpCenterSettings } from "@/services/knowledge-public.service";
import { HelpCenterSearch, ShortcutHint, useSearchShortcut } from "./help-center-search";
import { brandColor, isLightColor } from "./help-center-brand";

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

/**
 * `home`: large hero whose search shows results on the page itself (`searchValue` / `onSearchChange`).
 * `docs`: slim sticky header for collections and articles, whose search suggests articles as you type.
 */
export type HelpCenterShellVariant = "home" | "docs";

interface HelpCenterShellProps {
  tenantId: string;
  children: ReactNode;
  variant?: HelpCenterShellVariant;
  /** Shown in the browser tab before the site name, e.g. the article title. */
  pageTitle?: string;
  searchValue?: string;
  onSearchChange?: (value: string) => void;
}

export function HelpCenterShell({
  tenantId,
  children,
  variant = "docs",
  pageTitle,
  searchValue = "",
  onSearchChange,
}: HelpCenterShellProps) {
  const [settings, setSettings] = useState<PublicHelpCenterSettings>(DEFAULT_SETTINGS);

  useEffect(() => {
    knowledgePublicService
      .getSettings(tenantId)
      .then(setSettings)
      .catch(() => {
      });
  }, [tenantId]);

  useEffect(() => {
    document.title = pageTitle ? `${pageTitle} | ${settings.siteName}` : settings.siteName;
  }, [pageTitle, settings.siteName]);

  const heroColor = brandColor(settings.primaryColor);
  const heroIsLight = isLightColor(heroColor);
  const brand = (
    <span className="flex min-w-0 items-center gap-2.5">
      {settings.logoUrl && (
        // eslint-disable-next-line @next/next/no-img-element
        <img src={settings.logoUrl} alt="" className="h-8 w-auto max-w-[8rem] shrink-0 object-contain" />
      )}
      <span className="truncate">{settings.siteName}</span>
    </span>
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
          <header
            style={{ backgroundColor: heroColor }}
            className={`print:hidden ${heroIsLight ? "text-slate-950" : "text-white"}`}
          >
            <div className="mx-auto w-full max-w-5xl px-4 pb-12 pt-6 sm:px-6 lg:px-8">
              <Link
                href={`/help/${tenantId}`}
                className="inline-flex text-sm font-semibold tracking-tight hover:opacity-80"
              >
                {brand}
              </Link>
              {settings.tagline && (
                <h1 className="mx-auto mt-10 max-w-2xl text-center text-3xl font-semibold tracking-tight sm:text-4xl">
                  {settings.tagline}
                </h1>
              )}
              <div className="mx-auto mt-8 max-w-xl">
                <HeroSearch value={searchValue} onChange={onSearchChange} light={heroIsLight} />
              </div>
            </div>
          </header>
        ) : (
          <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/95 backdrop-blur print:hidden">
            <div className="mx-auto flex w-full max-w-7xl flex-wrap items-center gap-x-6 gap-y-3 px-4 py-3 sm:flex-nowrap sm:px-6 lg:px-8">
              <Link
                href={`/help/${tenantId}`}
                className="min-w-0 shrink-0 text-base font-semibold tracking-tight text-slate-950 hover:opacity-80"
              >
                {brand}
              </Link>
              <div className="w-full sm:ml-auto sm:max-w-sm">
                <HelpCenterSearch tenantId={tenantId} />
              </div>
            </div>
          </header>
        )}

        <main id="help-main" className="flex-1">
          {children}
        </main>

        <footer className="border-t border-slate-100 py-10 text-center text-sm text-slate-400 print:hidden">
          <p className="font-medium text-slate-500">{settings.siteName}</p>
          <p className="mt-1 text-xs">Powered by NexusHub</p>
        </footer>
      </div>
    </ConfigProvider>
  );
}

function HeroSearch({
  value,
  onChange,
  light,
}: {
  value: string;
  onChange?: (value: string) => void;
  /** The hero background is light, so the field uses dark text. */
  light: boolean;
}) {
  const inputRef = useRef<HTMLInputElement>(null);
  useSearchShortcut(inputRef);

  return (
    <div
      className={`flex items-center gap-3 rounded-2xl px-5 py-3.5 transition ${
        light ? "bg-white/70 focus-within:bg-white" : "bg-white/10 focus-within:bg-white/15"
      }`}
    >
      <SearchOutlined className={light ? "text-slate-500!" : "text-white/60!"} />
      <input
        ref={inputRef}
        type="search"
        value={value}
        onChange={(e) => onChange?.(e.target.value)}
        placeholder="Search for articles…"
        aria-label="Search for articles"
        className={`w-full bg-transparent text-base focus:outline-none ${
          light ? "text-slate-950 placeholder:text-slate-500" : "text-white placeholder:text-white/60"
        }`}
      />
      <ShortcutHint tone={light ? "light" : "dark"} />
    </div>
  );
}
