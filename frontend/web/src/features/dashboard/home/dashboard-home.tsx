"use client";

import Link from "next/link";
import { useSetupChecklist, type SetupStep } from "./use-setup-checklist";

function StepMarker({ completed }: { completed: boolean }) {
  return completed ? (
    <span className="flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-emerald-500 text-white">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="4" className="h-2.5 w-2.5">
        <polyline points="20 6 9 17 4 12" />
      </svg>
    </span>
  ) : (
    <span className="h-4 w-4 shrink-0 rounded-full border border-slate-500" />
  );
}

function SetupSection({ steps, allDone }: { steps: SetupStep[]; allDone: boolean }) {
  const current = steps.find((step) => !step.completed);
  const others = steps.filter((step) => step.id !== current?.id);

  return (
    <section className="rounded-[28px] border border-white/8 bg-[#151922] p-6 shadow-[0_20px_60px_rgba(0,0,0,0.28)]">
      {allDone || !current ? (
        <>
          <div className="flex items-center gap-3 text-sm font-semibold text-white">
            <StepMarker completed />
            Your workspace is all set
          </div>
          <p className="mt-4 max-w-2xl text-base leading-7 text-slate-300">
            Channels, teammates, brand, knowledge and Fin are configured. Head to the inbox to start helping customers.
          </p>
          <div className="mt-6">
            <Link
              href="/dashboard/inbox"
              className="inline-block rounded-full bg-white px-5 py-3 text-sm font-semibold text-slate-950"
            >
              Open inbox
            </Link>
          </div>
        </>
      ) : (
        <>
          <div className="flex items-center gap-3 text-sm font-semibold text-white">
            <StepMarker completed={false} />
            {current.title}
          </div>
          <p className="mt-4 max-w-2xl text-base leading-7 text-slate-300">{current.description}</p>
          <div className="mt-6">
            <Link
              href={current.href}
              className="inline-block rounded-full bg-white px-5 py-3 text-sm font-semibold text-slate-950"
            >
              {current.title}
            </Link>
          </div>
        </>
      )}

      <div className="mt-8 divide-y divide-white/8 overflow-hidden rounded-[22px] border border-white/8">
        {others.map((step) => (
          <Link
            key={step.id}
            href={step.href}
            className="flex items-center justify-between bg-[#10141b] px-5 py-4 transition hover:bg-[#141922]"
          >
            <div className="flex items-center gap-3">
              <StepMarker completed={step.completed} />
              <span
                className={[
                  "text-sm font-medium",
                  step.completed ? "text-slate-500 line-through" : "text-white",
                ].join(" ")}
              >
                {step.title}
              </span>
            </div>
            <span className="text-slate-500">›</span>
          </Link>
        ))}
      </div>
    </section>
  );
}

function WelcomeSection() {
  return (
    <section className="rounded-[28px] border border-white/8 bg-[#151922] p-6 shadow-[0_20px_60px_rgba(0,0,0,0.28)]">
      <div className="text-sm font-semibold text-white">Welcome back</div>
      <p className="mt-4 max-w-2xl text-base leading-7 text-slate-300">
        Conversations from every connected channel land in the inbox.
      </p>
      <div className="mt-6">
        <Link
          href="/dashboard/inbox"
          className="inline-block rounded-full bg-white px-5 py-3 text-sm font-semibold text-slate-950"
        >
          Open inbox
        </Link>
      </div>
    </section>
  );
}

export function DashboardHome() {
  const setup = useSetupChecklist();

  return (
    <div className="h-full overflow-auto p-6 lg:p-8">
      <div className="mx-auto max-w-6xl">
        {setup.visible && setup.ready && (
          <div className="mb-6 flex items-center gap-3 text-sm text-slate-400">
            <StepMarker completed={setup.allDone} />
            Get set up
            <span className="rounded-full border border-white/10 px-2 py-1 text-xs text-slate-300">
              {setup.completedCount} / {setup.total} steps
            </span>
          </div>
        )}

        <h1 className="max-w-4xl text-4xl font-semibold tracking-tight text-white sm:text-5xl">
          Get started with AI-first customer support
        </h1>

        <div className="mt-10 grid gap-6 xl:grid-cols-[1.2fr_0.9fr]">
          {setup.visible ? (
            setup.ready ? (
              <SetupSection steps={setup.steps} allDone={setup.allDone} />
            ) : (
              <section className="h-[360px] animate-pulse rounded-[28px] border border-white/8 bg-[#151922]" />
            )
          ) : (
            <WelcomeSection />
          )}

          <aside className="rounded-[28px] border border-white/8 bg-[#151922] p-6 shadow-[0_20px_60px_rgba(0,0,0,0.28)]">
            <div className="text-sm font-semibold uppercase tracking-[0.2em] text-slate-400">
              Preview
            </div>
            <div className="mt-5 rounded-[24px] border border-white/8 bg-[linear-gradient(180deg,#f6f1e4,#d7d0c4)] p-4 text-slate-900">
              <div className="rounded-[22px] bg-white/90 p-4 shadow-lg">
                <div className="text-sm font-semibold">Views</div>
                <div className="mt-4 space-y-3 text-sm">
                  {[
                    ["All channels", "47"],
                    ["Messenger", "21"],
                    ["Email", "14"],
                    ["WhatsApp & Social", "7"],
                    ["Phone & SMS", "5"],
                  ].map(([label, value]) => (
                    <div
                      key={label}
                      className="flex items-center justify-between rounded-2xl bg-slate-100 px-3 py-2"
                    >
                      <span>{label}</span>
                      <span className="text-slate-500">{value}</span>
                    </div>
                  ))}
                </div>
              </div>
            </div>
          </aside>
        </div>
      </div>
    </div>
  );
}
