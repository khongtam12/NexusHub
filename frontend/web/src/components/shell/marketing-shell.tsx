"use client";

import Link from "next/link";
import { useRouter } from "next/navigation";
import type { ReactNode } from "react";

export function MarketingHeader() {
  const router = useRouter();

  return (
    <header className="sticky top-0 z-40 border-b border-black/5 bg-white/80 backdrop-blur-xl">
      <div className="mx-auto flex h-[72px] w-full max-w-7xl items-center justify-between px-4 py-3 sm:px-6 lg:px-8">
        <Link href="/" className="flex items-center gap-3">
          <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-slate-950 text-sm font-semibold text-white shadow-sm">
            AI
          </span>
          <span className="leading-tight">
            <span className="block text-sm font-semibold tracking-wide text-slate-950">
              AI Helpdesk
            </span>
            <span className="block text-xs text-slate-500">
              Intercom-inspired workspace
            </span>
          </span>
        </Link>

        <nav className="hidden items-center gap-7 text-sm text-slate-600 md:flex">
          <a href="#product" className="transition hover:text-slate-950">
            Product
          </a>
          <a href="#solutions" className="transition hover:text-slate-950">
            Solutions
          </a>
          <a href="#pricing" className="transition hover:text-slate-950">
            Pricing
          </a>
          <a href="#customers" className="transition hover:text-slate-950">
            Customers
          </a>
        </nav>

        <div className="flex items-center gap-3">
          <button
            type="button"
            onClick={() => router.push("/login")}
            className="hidden rounded-full border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 transition hover:border-slate-300 hover:text-slate-950 sm:inline-flex"
          >
            Login
          </button>
          <button
            type="button"
            onClick={() => router.push("/register")}
            className="hidden rounded-full border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 transition hover:border-slate-300 hover:text-slate-950 sm:inline-flex"
          >
            Register
          </button>
          <button
            type="button"
            onClick={() => router.push("/dashboard")}
            className="hidden rounded-full border border-slate-200 px-4 py-2 text-sm font-medium text-slate-700 transition hover:border-slate-300 hover:text-slate-950 sm:inline-flex"
          >
            View dashboard
          </button>
          <button
            type="button"
            onClick={() => router.push("/dashboard")}
            className="rounded-full bg-slate-950 px-4 py-2 text-sm font-semibold text-white shadow-sm transition hover:bg-slate-800"
          >
            Start trial
          </button>
        </div>
      </div>
    </header>
  );
}

export function MarketingFooter() {
  return (
    <footer className="border-t border-black/5 bg-white">
      <div className="mx-auto grid max-w-7xl gap-10 px-4 py-14 sm:px-6 lg:grid-cols-[1.2fr_1fr] lg:px-8">
        <div>
          <div className="flex items-center gap-3">
            <span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-slate-950 text-sm font-semibold text-white">
              AI
            </span>
            <div>
              <div className="text-sm font-semibold text-slate-950">AI Helpdesk</div>
              <div className="text-sm text-slate-500">Built for AI-first customer support.</div>
            </div>
          </div>
          <p className="mt-4 max-w-xl text-sm leading-6 text-slate-500">
            A clean, Intercom-style experience for inboxes, AI agents, knowledge, and
            customer operations.
          </p>
        </div>

        <div className="grid grid-cols-2 gap-8 text-sm text-slate-500 sm:grid-cols-3">
          <div>
            <div className="font-semibold text-slate-950">Product</div>
            <ul className="mt-3 space-y-2">
              <li>Inbox</li>
              <li>Fin AI Agent</li>
              <li>Knowledge</li>
            </ul>
          </div>
          <div>
            <div className="font-semibold text-slate-950">Company</div>
            <ul className="mt-3 space-y-2">
              <li>About</li>
              <li>Customers</li>
              <li>Careers</li>
            </ul>
          </div>
          <div>
            <div className="font-semibold text-slate-950">Resources</div>
            <ul className="mt-3 space-y-2">
              <li>Docs</li>
              <li>Support</li>
              <li>Pricing</li>
            </ul>
          </div>
        </div>
      </div>
    </footer>
  );
}

export function MarketingSection({
  eyebrow,
  title,
  description,
  children,
  id,
}: {
  eyebrow?: string;
  title: string;
  description?: string;
  children?: ReactNode;
  id?: string;
}) {
  return (
    <section id={id} className="scroll-mt-24 py-16 sm:py-20">
      <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
        {eyebrow ? (
          <div className="text-xs font-semibold uppercase tracking-[0.22em] text-slate-500">
            {eyebrow}
          </div>
        ) : null}
        <div className="mt-4 grid gap-6 lg:grid-cols-[1.2fr_1fr] lg:items-end">
          <div>
            <h2 className="text-3xl font-semibold tracking-tight text-slate-950 sm:text-4xl">
              {title}
            </h2>
            {description ? (
              <p className="mt-4 max-w-2xl text-base leading-7 text-slate-600">
                {description}
              </p>
            ) : null}
          </div>
          {children}
        </div>
      </div>
    </section>
  );
}
