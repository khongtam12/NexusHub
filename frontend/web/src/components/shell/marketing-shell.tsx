"use client";

import Link from "next/link";
import { SUPPORT_EMAIL, buildSupportMailto } from "@/constants/support";
import { useState } from "react";
import { Menu, X } from "lucide-react";
import { useAuthStore } from "@/stores/auth-store";

export function NexusHubMark({ className = "h-9 w-9" }: { className?: string }) {
  return (
    <span
      className={`inline-flex shrink-0 items-center justify-center rounded-lg bg-[#0B0D12] text-white ${className}`}
      aria-hidden="true"
    >
      <svg viewBox="0 0 32 32" className="h-5 w-5 fill-current">
        <path d="M5 8h2v16H5zm4-3h2v22H9zm4 6h2v10h-2zm4-3h2v16h-2zm4 6h2v10h-2zm4-3h2v22h-2z" />
      </svg>
    </span>
  );
}

const NAV_ITEMS = [
  { href: "#channels", label: "Channels" },
  { href: "#capabilities", label: "Capabilities" },
  { href: "#workflow", label: "Workflow" },
  { href: "#plans", label: "Plans" },
];

export function MarketingHeader() {
  const [mobileOpen, setMobileOpen] = useState(false);
  const initialized = useAuthStore((state) => state.initialized);
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const user = useAuthStore((state) => state.user);

  const showAuthedActions = initialized && isAuthenticated && !!user;

  return (
    <header className="sticky top-0 z-40 border-b border-slate-200/80 bg-[#FAFAFB]/90 backdrop-blur-md">
      <div className="mx-auto flex h-16 w-full max-w-7xl items-center justify-between px-4 sm:px-6 lg:px-8">
        <Link
          href="/"
          className="flex items-center gap-2.5 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600 rounded-lg"
        >
          <NexusHubMark />
          <span className="leading-tight">
            <span className="block text-sm font-semibold tracking-tight text-slate-950">
              NexusHub
            </span>
            <span className="block text-[11px] text-slate-500">
              Support &amp; Fin AI workspace
            </span>
          </span>
        </Link>

        <nav aria-label="Primary navigation" className="hidden items-center gap-7 text-sm font-medium text-slate-600 md:flex">
          {NAV_ITEMS.map((item) => (
            <a
              key={item.href}
              href={item.href}
              className="transition hover:text-slate-950 focus-visible:outline-2 focus-visible:outline-offset-4 focus-visible:outline-sky-600 rounded"
            >
              {item.label}
            </a>
          ))}
        </nav>

        <div className="hidden items-center gap-2.5 md:flex">
          {showAuthedActions ? (
            <Link
              href="/dashboard"
              className="rounded-lg bg-[#0B0D12] px-4 py-2 text-sm font-semibold text-white transition hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
            >
              Open workspace
            </Link>
          ) : (
            <>
              <Link
                href="/login"
                className="rounded-lg px-3.5 py-2 text-sm font-medium text-slate-700 transition hover:bg-slate-100 hover:text-slate-950 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
              >
                Sign in
              </Link>
              <Link
                href="/register"
                className="rounded-lg bg-[#0B0D12] px-4 py-2 text-sm font-semibold text-white transition hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
              >
                Start free trial
              </Link>
            </>
          )}
        </div>

        <button
          type="button"
          onClick={() => setMobileOpen((prev) => !prev)}
          aria-expanded={mobileOpen}
          aria-label={mobileOpen ? "Close menu" : "Open menu"}
          className="inline-flex h-9 w-9 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-700 md:hidden focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
        >
          {mobileOpen ? <X className="h-4 w-4" /> : <Menu className="h-4 w-4" />}
        </button>
      </div>

      {mobileOpen && (
        <div className="border-t border-slate-200 bg-white px-4 py-4 md:hidden">
          <nav className="flex flex-col gap-1">
            {NAV_ITEMS.map((item) => (
              <a
                key={item.href}
                href={item.href}
                onClick={() => setMobileOpen(false)}
                className="rounded-lg px-3 py-2 text-sm font-medium text-slate-700 hover:bg-slate-50 hover:text-slate-950"
              >
                {item.label}
              </a>
            ))}
          </nav>
          <div className="mt-3 flex flex-col gap-2 border-t border-slate-100 pt-3">
            {showAuthedActions ? (
              <Link
                href="/dashboard"
                onClick={() => setMobileOpen(false)}
                className="rounded-lg bg-[#0B0D12] px-4 py-2.5 text-center text-sm font-semibold text-white"
              >
                Open workspace
              </Link>
            ) : (
              <>
                <Link
                  href="/login"
                  onClick={() => setMobileOpen(false)}
                  className="rounded-lg border border-slate-200 px-4 py-2 text-center text-sm font-medium text-slate-700"
                >
                  Sign in
                </Link>
                <Link
                  href="/register"
                  onClick={() => setMobileOpen(false)}
                  className="rounded-lg bg-[#0B0D12] px-4 py-2.5 text-center text-sm font-semibold text-white"
                >
                  Start free trial
                </Link>
              </>
            )}
          </div>
        </div>
      )}
    </header>
  );
}

export function MarketingFooter() {
  return (
    <footer className="border-t border-slate-200 bg-white">
      <div className="mx-auto grid max-w-7xl gap-10 px-4 py-12 sm:px-6 lg:grid-cols-[1.2fr_1fr] lg:px-8">
        <div>
          <div className="flex items-center gap-2.5">
            <NexusHubMark />
            <div>
              <div className="text-sm font-semibold text-slate-950">NexusHub</div>
              <div className="text-xs text-slate-500">
                Multi-tenant customer operations and grounded AI support.
              </div>
            </div>
          </div>
          <p className="mt-4 max-w-md text-sm leading-6 text-slate-500">
            Unify Web Widget, Email, Facebook Messenger, and Telegram inside shared team inboxes with citation-verified Fin AI and controlled rollouts.
          </p>
        </div>

        <div className="grid grid-cols-2 gap-8 text-sm sm:grid-cols-3">
          <div>
            <div className="font-semibold text-slate-950">Workspace</div>
            <ul className="mt-3 space-y-2 text-slate-600">
              <li>
                <Link href="/dashboard/inbox" className="hover:text-slate-950">
                  Team Inbox
                </Link>
              </li>
              <li>
                <Link href="/dashboard/ai-agent" className="hover:text-slate-950">
                  Fin AI Agent
                </Link>
              </li>
              <li>
                <Link href="/dashboard/knowledge" className="hover:text-slate-950">
                  Knowledge &amp; Help Center
                </Link>
              </li>
              <li>
                <Link href="/dashboard/outbound" className="hover:text-slate-950">
                  Outbound
                </Link>
              </li>
            </ul>
          </div>
          <div>
            <div className="font-semibold text-slate-950">Platform</div>
            <ul className="mt-3 space-y-2 text-slate-600">
              <li>
                <a href="#channels" className="hover:text-slate-950">
                  Channels
                </a>
              </li>
              <li>
                <a href="#capabilities" className="hover:text-slate-950">
                  Capabilities
                </a>
              </li>
              <li>
                <a href="#workflow" className="hover:text-slate-950">
                  Onboarding workflow
                </a>
              </li>
              <li>
                <a href="#plans" className="hover:text-slate-950">
                  Plans
                </a>
              </li>
            </ul>
          </div>
          <div>
            <div className="font-semibold text-slate-950">Get started</div>
            <ul className="mt-3 space-y-2 text-slate-600">
              <li>
                <Link href="/register" className="hover:text-slate-950">
                  Create account
                </Link>
              </li>
              <li>
                <Link href="/login" className="hover:text-slate-950">
                  Sign in
                </Link>
              </li>
              <li>
                <Link href="/workspace/new" className="hover:text-slate-950">
                  New workspace
                </Link>
              </li>
            </ul>
          </div>
        </div>
      </div>

      <div className="border-t border-slate-100 bg-[#FAFAFB]">
        <div className="mx-auto flex max-w-7xl flex-col gap-2 px-4 py-4 text-xs text-slate-500 sm:flex-row sm:items-center sm:justify-between sm:px-6 lg:px-8">
          <span>NexusHub Workspace Platform</span>
          <div className="flex flex-wrap items-center gap-x-4 gap-y-1">
            <span>Includes a 14-day Essential trial on every newly created workspace.</span>
            <a
              href={buildSupportMailto({ subject: "NexusHub Support Inquiry" })}
              className="font-medium text-slate-700 hover:text-slate-950 hover:underline"
            >
              Support: {SUPPORT_EMAIL}
            </a>
          </div>
        </div>
      </div>
    </footer>
  );
}
