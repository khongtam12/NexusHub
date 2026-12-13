"use client";

import Link from "next/link";
import { useEffect, useMemo, useState } from "react";
import {
  Check,
  Globe,
  Mail,
  MessageSquare,
  Send,
} from "lucide-react";
import {
  PLAN_FEATURE_LABELS,
  PLAN_TIER_CONFIGS,
  formatQuotaHuman,
} from "@/constants/plan-features";
import type {
  BillingCycle,
  PlanPrice,
  SubscriptionPlan,
} from "@/services/subscription.service";
import { useAuthStore } from "@/stores/auth-store";
import {
  CapabilitiesShowcase,
  HeroWorkspacePreview,
} from "./marketing-showcase";

interface PlanDisplayCard {
  code: string;
  name: string;
  tierBadge: string;
  tagline: string;
  recommended: boolean;
  quotas: string[];
  features: string[];
  monthlyPrice: PlanPrice | null;
  annualPrice: PlanPrice | null;
}

const QUOTA_ORDER = [
  "MAX_AGENTS",
  "MAX_CHANNELS",
  "MAX_TEAM_INBOXES",
  "MAX_BRANDS",
  "MAX_KB_SIZE_MB",
] as const;

const FALLBACK_PLANS: PlanDisplayCard[] = [
  {
    code: "ESSENTIAL",
    name: "Essential",
    tierBadge: "14-day trial included",
    tagline: PLAN_TIER_CONFIGS.ESSENTIAL.subtitle,
    recommended: false,
    quotas: [
      "5 teammates",
      "3 channels",
      "1 team inbox",
      "1 brand",
      "100 MB knowledge",
    ],
    features: [
      "Shared team inbox",
      "Fin AI Agent & automated replies",
      "Knowledge base & Help Center",
      "Contact and company management",
    ],
    monthlyPrice: null,
    annualPrice: null,
  },
  {
    code: "ADVANCED",
    name: "Advanced",
    tierBadge: "Most popular",
    tagline: PLAN_TIER_CONFIGS.ADVANCED.subtitle,
    recommended: true,
    quotas: [
      "25 teammates",
      "10 channels",
      "10 team inboxes",
      "1 brand",
      "1,000 MB knowledge",
    ],
    features: [
      "Everything in Essential",
      "Round-robin & balanced workload assignment",
      "Office hours & assignment limits",
      "Outbound campaigns, reports & workflows",
    ],
    monthlyPrice: null,
    annualPrice: null,
  },
  {
    code: "EXPERT",
    name: "Expert",
    tierBadge: "Full governance",
    tagline: PLAN_TIER_CONFIGS.EXPERT.subtitle,
    recommended: false,
    quotas: [
      "100 teammates",
      "50 channels",
      "Unlimited team inboxes",
      "Unlimited brands",
      "9.8 GB knowledge",
    ],
    features: [
      "Everything in Advanced",
      "SLA policies & target tracking",
      "Skill-based conversation routing",
      "Multiple brands, SSO & compliance controls",
    ],
    monthlyPrice: null,
    annualPrice: null,
  },
];

const CHANNELS = [
  {
    name: "Web Chat Widget",
    icon: Globe,
    detail:
      "Embed an origin-verified chat script on your site with real-time WebSocket messaging and greeting state.",
  },
  {
    name: "Email & Auto-Reply",
    icon: Mail,
    detail:
      "Connect IMAP/SMTP mailboxes, compose dynamic templates, and trigger filtered auto-replies with cooldowns.",
  },
  {
    name: "Facebook Messenger",
    icon: MessageSquare,
    detail:
      "Receive HMAC-SHA256 verified page webhooks and reply inside the same shared agent queue.",
  },
  {
    name: "Telegram Bot",
    icon: Send,
    detail:
      "Authenticate incoming bot updates via per-channel secret tokens and route threads into team inboxes.",
  },
];

const WORKFLOW_STEPS = [
  {
    step: "01",
    title: "Create a workspace",
    description:
      "Set up an isolated tenant with your company size profile, Owner role, and an automatic 14-day Essential trial.",
  },
  {
    step: "02",
    title: "Connect channels",
    description:
      "Configure Web Widget, Email, Facebook Messenger, or Telegram and bind incoming traffic to team inboxes.",
  },
  {
    step: "03",
    title: "Invite teammates",
    description:
      "Assign Owner, Admin, Agent, or custom RBAC roles and balance workloads across primary and secondary agents.",
  },
  {
    step: "04",
    title: "Index knowledge",
    description:
      "Upload PDFs or write Help Center articles into versioned Knowledge Generations for vector and BM25 search.",
  },
  {
    step: "05",
    title: "Verify & go live",
    description:
      "Test replies in Test Lab, evaluate Golden Suite regression, clear all 5 release gates, and enable Fin AI.",
  },
];

function getPublicApiBaseUrl(): string {
  if (process.env.NEXT_PUBLIC_API_URL) {
    return process.env.NEXT_PUBLIC_API_URL;
  }
  if (typeof window !== "undefined") {
    const protocol = window.location.protocol === "https:" ? "https:" : "http:";
    return `${protocol}//${window.location.hostname}:8080/api/v1`;
  }
  return "http://localhost:8080/api/v1";
}

function formatPlanMoney(amountMinor: number, currency: string): string {
  const zeroDecimal = ["VND", "JPY", "KRW"].includes(currency.toUpperCase());
  const divisor = zeroDecimal ? 1 : 100;
  return new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency,
    maximumFractionDigits: 0,
  }).format(amountMinor / divisor);
}

function buildPlanDisplay(plan: SubscriptionPlan): PlanDisplayCard {
  const code = plan.code.toUpperCase();
  const tierConfig = PLAN_TIER_CONFIGS[code];

  const quotas = QUOTA_ORDER.map((key) => {
    const q = plan.quotas?.[key];
    if (!q) return null;
    const formatted = formatQuotaHuman(key, q);
    return key === "MAX_KB_SIZE_MB" ? `${formatted} knowledge` : formatted;
  }).filter((item): item is string => item !== null);

  const features: string[] = [];
  if (tierConfig?.inheritedFrom) {
    features.push(`Everything in ${tierConfig.inheritedFrom}`);
  }
  if (tierConfig?.curatedFeatures) {
    for (const item of tierConfig.curatedFeatures) {
      if (item.key.startsWith("MAX_")) {
        if (plan.quotas?.[item.key]) features.push(item.label);
      } else if (plan.features?.[item.key]) {
        features.push(item.label);
      }
    }
  } else {
    for (const [key, enabled] of Object.entries(plan.features ?? {})) {
      if (enabled) {
        features.push(PLAN_FEATURE_LABELS[key] ?? key);
      }
    }
  }

  const monthlyPrice =
    plan.prices?.find((item) => item.billingCycle === "MONTHLY") ?? null;
  const annualPrice =
    plan.prices?.find((item) => item.billingCycle === "ANNUAL") ?? null;

  const badge = tierConfig?.isPopular
    ? "Most popular"
    : code === "ESSENTIAL"
      ? "14-day trial included"
      : "Full governance";

  return {
    code,
    name: plan.name,
    tierBadge: badge,
    tagline: plan.description || tierConfig?.subtitle || "",
    recommended: !!tierConfig?.isPopular,
    quotas,
    features: features.slice(0, 5),
    monthlyPrice,
    annualPrice,
  };
}

export function MarketingHome() {
  const [livePlans, setLivePlans] = useState<SubscriptionPlan[] | null>(null);
  const [billingCycle, setBillingCycle] = useState<BillingCycle>("MONTHLY");

  const initialized = useAuthStore((state) => state.initialized);
  const isAuthenticated = useAuthStore((state) => state.isAuthenticated);
  const user = useAuthStore((state) => state.user);

  useEffect(() => {
    const controller = new AbortController();
    const timer = window.setTimeout(() => controller.abort(), 4500);

    fetch(`${getPublicApiBaseUrl()}/subscription/plans`, {
      method: "GET",
      headers: { Accept: "application/json" },
      signal: controller.signal,
    })
      .then(async (res) => {
        if (!res.ok) return null;
        const body = (await res.json()) as { data?: SubscriptionPlan[] };
        if (!Array.isArray(body?.data) || body.data.length === 0) return null;
        return [...body.data].sort((a, b) => a.tierRank - b.tierRank);
      })
      .then((plans) => {
        if (plans) setLivePlans(plans);
      })
      .catch(() => {
        // Backend unreachable or disabled: keep clean non-priced fallback tier cards
      })
      .finally(() => {
        window.clearTimeout(timer);
      });

    return () => {
      window.clearTimeout(timer);
      controller.abort();
    };
  }, []);

  const planCards = useMemo<PlanDisplayCard[]>(() => {
    if (!livePlans || livePlans.length === 0) return FALLBACK_PLANS;
    return livePlans.map(buildPlanDisplay);
  }, [livePlans]);

  const hasLivePrices = useMemo(
    () =>
      planCards.some((card) => card.monthlyPrice !== null || card.annualPrice !== null),
    [planCards],
  );

  const annualDiscountPct = useMemo(() => {
    let maxSave = 0;
    for (const card of planCards) {
      if (
        card.monthlyPrice &&
        card.annualPrice &&
        card.monthlyPrice.currency === card.annualPrice.currency
      ) {
        const monthlyTotal =
          card.monthlyPrice.totalMinor ?? card.monthlyPrice.amountMinor;
        const annualTotal =
          card.annualPrice.totalMinor ?? card.annualPrice.amountMinor;
        if (monthlyTotal > 0 && annualTotal > 0) {
          const pct = Math.round((1 - annualTotal / (monthlyTotal * 12)) * 100);
          if (pct > maxSave) maxSave = pct;
        }
      }
    }
    return maxSave;
  }, [planCards]);

  const authed = initialized && isAuthenticated && !!user;
  const primaryHref = authed ? "/dashboard" : "/register";
  const primaryLabel = authed ? "Open workspace" : "Start 14-day trial";
  const billingHref = authed ? "/dashboard/settings?tab=billing" : "/register";

  return (
    <main>
      {/* Hero */}
      <section className="mx-auto grid max-w-7xl items-center gap-10 px-4 pb-16 pt-12 sm:px-6 lg:grid-cols-[0.95fr_1.05fr] lg:gap-12 lg:px-8 lg:pb-20 lg:pt-16">
        <div className="max-w-xl">
          <h1 className="text-4xl font-semibold leading-[1.12] tracking-tight text-slate-950 sm:text-5xl">
            Customer support and verified AI in one workspace.
          </h1>
          <p className="mt-5 text-base leading-7 text-slate-600 sm:text-lg sm:leading-8">
            Route Web Widget, Email, Facebook, and Telegram conversations into shared team inboxes. Let Fin AI answer from cited documents, enforce policy guardrails, and hand off seamlessly to agents.
          </p>

          <div className="mt-7 flex flex-wrap items-center gap-3">
            <Link
              href={primaryHref}
              className="rounded-lg bg-[#0B0D12] px-5 py-2.5 text-sm font-semibold text-white transition hover:bg-slate-800 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
            >
              {primaryLabel}
            </Link>
            <a
              href="#capabilities"
              className="rounded-lg border border-slate-300 bg-white px-5 py-2.5 text-sm font-medium text-slate-800 transition hover:border-slate-400 hover:bg-slate-50 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600"
            >
              Explore capabilities
            </a>
          </div>

          <dl className="mt-10 grid grid-cols-1 gap-4 border-t border-slate-200 pt-6 sm:grid-cols-3">
            <div>
              <dt className="text-xs font-medium text-slate-500">
                Omnichannel input
              </dt>
              <dd className="mt-1 text-sm font-semibold text-slate-950">
                4 synced channels
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium text-slate-500">
                Grounded retrieval
              </dt>
              <dd className="mt-1 text-sm font-semibold text-slate-950">
                Hybrid RAG + MMR
              </dd>
            </div>
            <div>
              <dt className="text-xs font-medium text-slate-500">
                Trial onboarding
              </dt>
              <dd className="mt-1 text-sm font-semibold text-slate-950">
                14-day Essential plan
              </dd>
            </div>
          </dl>
        </div>

        <HeroWorkspacePreview />
      </section>

      {/* Channels Strip */}
      <section
        id="channels"
        className="scroll-mt-20 border-y border-slate-200 bg-white py-12"
      >
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col justify-between gap-2 sm:flex-row sm:items-end">
            <div>
              <h2 className="text-xl font-semibold tracking-tight text-slate-950">
                Connected customer channels
              </h2>
              <p className="mt-1 text-sm text-slate-600">
                Every incoming message enters a tenant-isolated pipeline with permission and channel validation.
              </p>
            </div>
            <span className="font-mono text-xs text-slate-500">
              channel-service · notification-service
            </span>
          </div>

          <div className="mt-7 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
            {CHANNELS.map((channel) => {
              const Icon = channel.icon;
              return (
                <div
                  key={channel.name}
                  className="rounded-xl border border-slate-200 bg-[#FAFAFB] p-5"
                >
                  <div className="flex items-center gap-2.5">
                    <span className="flex h-8 w-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-800">
                      <Icon className="h-4 w-4" aria-hidden="true" />
                    </span>
                    <h3 className="text-sm font-semibold text-slate-950">
                      {channel.name}
                    </h3>
                  </div>
                  <p className="mt-3 text-sm leading-6 text-slate-600">
                    {channel.detail}
                  </p>
                </div>
              );
            })}
          </div>
        </div>
      </section>

      {/* Capabilities Showcase */}
      <section id="capabilities" className="scroll-mt-20 py-16 sm:py-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="max-w-2xl">
            <h2 className="text-3xl font-semibold tracking-tight text-slate-950">
              Designed for day-to-day support operations and safe AI rollouts
            </h2>
            <p className="mt-3 text-base leading-7 text-slate-600">
              Select a subsystem below to inspect how NexusHub structures routing, retrieval, guardrails, and pre-release regression testing.
            </p>
          </div>

          <div className="mt-10">
            <CapabilitiesShowcase />
          </div>
        </div>
      </section>

      {/* Onboarding Workflow */}
      <section
        id="workflow"
        className="scroll-mt-20 border-y border-slate-200 bg-[#F1F5F9]/70 py-16 sm:py-20"
      >
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
            <div className="max-w-2xl">
              <h2 className="text-3xl font-semibold tracking-tight text-slate-950">
                From workspace creation to live AI answers in five steps
              </h2>
              <p className="mt-3 text-base leading-7 text-slate-600">
                Mirrors the built-in onboarding checklist inside the workspace dashboard.
              </p>
            </div>
            <Link
              href={authed ? "/workspace/new" : "/register"}
              className="inline-flex items-center justify-center rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-800 transition hover:border-slate-400 hover:text-slate-950"
            >
              {authed ? "Create new workspace" : "Create your account"}
            </Link>
          </div>

          <ol className="mt-10 grid gap-4 md:grid-cols-2 lg:grid-cols-5">
            {WORKFLOW_STEPS.map((item) => (
              <li
                key={item.step}
                className="rounded-xl border border-slate-200 bg-white p-5"
              >
                <div className="font-mono text-xs font-semibold text-sky-700">
                  Step {item.step}
                </div>
                <h3 className="mt-2 text-sm font-semibold text-slate-950">
                  {item.title}
                </h3>
                <p className="mt-2 text-sm leading-6 text-slate-600">
                  {item.description}
                </p>
              </li>
            ))}
          </ol>
        </div>
      </section>

      {/* Workspace Plans */}
      <section id="plans" className="scroll-mt-20 py-16 sm:py-20">
        <div className="mx-auto max-w-7xl px-4 sm:px-6 lg:px-8">
          <div className="flex flex-col justify-between gap-6 sm:flex-row sm:items-end">
            <div className="max-w-2xl">
              <h2 className="text-3xl font-semibold tracking-tight text-slate-950">
                Workspace plans &amp; entitlements
              </h2>
              <p className="mt-3 text-base leading-7 text-slate-600">
                {hasLivePrices
                  ? "Every new workspace starts with a 14-day Essential trial. Plan rates below are loaded live from the workspace billing catalog."
                  : "Every new workspace starts with a 14-day Essential trial. Live pricing and billing cycle options are managed inside Workspace Settings › Billing."}
              </p>
            </div>

            {hasLivePrices ? (
              <div
                className="inline-flex items-center rounded-lg border border-slate-200 bg-white p-1"
                role="group"
                aria-label="Billing cycle"
              >
                <button
                  type="button"
                  aria-pressed={billingCycle === "MONTHLY"}
                  onClick={() => setBillingCycle("MONTHLY")}
                  className={[
                    "rounded-md px-3 py-1.5 text-xs font-semibold transition",
                    billingCycle === "MONTHLY"
                      ? "bg-[#0B0D12] text-white"
                      : "text-slate-600 hover:text-slate-950",
                  ].join(" ")}
                >
                  Monthly
                </button>
                <button
                  type="button"
                  aria-pressed={billingCycle === "ANNUAL"}
                  onClick={() => setBillingCycle("ANNUAL")}
                  className={[
                    "flex items-center gap-1.5 rounded-md px-3 py-1.5 text-xs font-semibold transition",
                    billingCycle === "ANNUAL"
                      ? "bg-[#0B0D12] text-white"
                      : "text-slate-600 hover:text-slate-950",
                  ].join(" ")}
                >
                  <span>Annual</span>
                  {annualDiscountPct > 0 && (
                    <span
                      className={[
                        "rounded px-1.5 py-0.5 text-[10px]",
                        billingCycle === "ANNUAL"
                          ? "bg-emerald-500/20 text-emerald-300"
                          : "bg-emerald-50 text-emerald-700",
                      ].join(" ")}
                    >
                      Save {annualDiscountPct}%
                    </span>
                  )}
                </button>
              </div>
            ) : (
              <Link
                href={billingHref}
                className="inline-flex items-center justify-center rounded-lg border border-slate-300 bg-white px-4 py-2 text-sm font-medium text-slate-800 transition hover:border-slate-400 hover:text-slate-950"
              >
                {authed ? "Open Billing settings" : "Sign up to manage plans"}
              </Link>
            )}
          </div>

          <div className="mt-10 grid gap-5 lg:grid-cols-3">
            {planCards.map((plan) => {
              const activePrice =
                billingCycle === "MONTHLY"
                  ? plan.monthlyPrice
                  : plan.annualPrice;
              const periodSuffix = billingCycle === "MONTHLY" ? "/mo" : "/yr";

              return (
                <div
                  key={plan.code}
                  className={[
                    "flex flex-col justify-between rounded-2xl border bg-white p-6",
                    plan.recommended
                      ? "border-slate-900 shadow-[0_12px_36px_rgba(15,23,42,0.08)]"
                      : "border-slate-200",
                  ].join(" ")}
                >
                  <div>
                    <div className="flex items-center justify-between gap-2">
                      <h3 className="text-lg font-semibold text-slate-950">
                        {plan.name}
                      </h3>
                      <span
                        className={[
                          "rounded-md border px-2 py-0.5 text-xs font-semibold",
                          plan.recommended
                            ? "border-sky-200 bg-sky-50 text-sky-700"
                            : "border-slate-200 bg-slate-50 text-slate-600",
                        ].join(" ")}
                      >
                        {plan.tierBadge}
                      </span>
                    </div>
                    <p className="mt-2 min-h-[44px] border-b border-slate-100 pb-4 text-sm leading-6 text-slate-600">
                      {plan.tagline}
                    </p>

                    {hasLivePrices && activePrice && (() => {
                      const displayTotal =
                        activePrice.totalMinor ?? activePrice.amountMinor;
                      const hasDiscount = (activePrice.discountMinor ?? 0) > 0;
                      const hasTax = (activePrice.taxPercent ?? 0) > 0;
                      return (
                        <div className="mt-4 border-b border-slate-100 pb-4">
                          <div className="flex flex-wrap items-baseline gap-1.5">
                            <span className="text-3xl font-semibold tracking-tight text-slate-950">
                              {formatPlanMoney(displayTotal, activePrice.currency)}
                            </span>
                            <span className="text-sm text-slate-500">
                              {periodSuffix}
                            </span>
                            {hasDiscount && (
                              <span className="text-xs text-slate-400 line-through">
                                {formatPlanMoney(
                                  activePrice.amountMinor,
                                  activePrice.currency,
                                )}
                              </span>
                            )}
                          </div>
                          {(hasDiscount || hasTax) && (
                            <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[11px]">
                              {hasDiscount && (activePrice.discountPercent ?? 0) > 0 && (
                                <span className="rounded bg-emerald-50 px-1.5 py-0.5 font-semibold text-emerald-700">
                                  -{activePrice.discountPercent}%
                                </span>
                              )}
                              {hasTax && (
                                <span className="text-slate-500">
                                  incl. {activePrice.taxPercent}% VAT
                                </span>
                              )}
                            </div>
                          )}
                          {billingCycle === "ANNUAL" && (
                            <div className="mt-1 text-xs text-slate-500">
                              ~
                              {formatPlanMoney(
                                Math.round(displayTotal / 12),
                                activePrice.currency,
                              )}
                              /mo billed annually
                            </div>
                          )}
                        </div>
                      );
                    })()}

                    <div className="mt-5">
                      <div className="text-xs font-semibold text-slate-900">
                        Workspace quotas
                      </div>
                      <ul className="mt-2.5 space-y-1.5 text-sm text-slate-700">
                        {plan.quotas.map((q) => (
                          <li key={q} className="font-mono text-xs text-slate-700">
                            • {q}
                          </li>
                        ))}
                      </ul>
                    </div>

                    <div className="mt-5">
                      <div className="text-xs font-semibold text-slate-900">
                        Included capabilities
                      </div>
                      <ul className="mt-2.5 space-y-2 text-sm text-slate-600">
                        {plan.features.map((feat) => (
                          <li key={feat} className="flex items-start gap-2">
                            <Check
                              className="mt-0.5 h-4 w-4 shrink-0 text-emerald-600"
                              aria-hidden="true"
                            />
                            <span>{feat}</span>
                          </li>
                        ))}
                      </ul>
                    </div>
                  </div>

                  <div className="mt-7">
                    <Link
                      href={billingHref}
                      className={[
                        "block w-full rounded-lg px-4 py-2.5 text-center text-sm font-semibold transition focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-sky-600",
                        plan.recommended
                          ? "bg-[#0B0D12] text-white hover:bg-slate-800"
                          : "border border-slate-300 bg-white text-slate-900 hover:bg-slate-50",
                      ].join(" ")}
                    >
                      {authed
                        ? `Select ${plan.name}`
                        : "Start 14-day Essential trial"}
                    </Link>
                  </div>
                </div>
              );
            })}
          </div>
        </div>
      </section>
    </main>
  );
}
