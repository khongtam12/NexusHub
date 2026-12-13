"use client";

import { useState } from "react";
import Link from "next/link";
import {
  AlertTriangle,
  ArrowLeft,
  ArrowRight,
  Check,
  Clock3,
  CreditCard,
  Loader2,
  ShieldCheck,
  X,
} from "lucide-react";
import {
  PLAN_FEATURE_LABELS,
  PLAN_TIER_CONFIGS,
  formatQuotaHuman,
} from "@/constants/plan-features";
import type {
  BillingCycle,
  ScheduledSubscriptionChange,
  SubscriptionChangePreview,
  SubscriptionPlan,
  SubscriptionStatus,
} from "@/services/subscription.service";

const QUOTA_MANAGE_ROUTES: Record<string, string> = {
  MAX_KB_SIZE_MB: "/dashboard/knowledge/contents",
  MAX_AGENTS: "/dashboard/settings?tab=teammates",
  MAX_CHANNELS: "/dashboard/settings?tab=channels",
  MAX_TEAM_INBOXES: "/dashboard/settings?tab=team-inbox",
  MAX_BRANDS: "/dashboard/settings?tab=brands",
};

interface BillingCheckoutReviewProps {
  currentPlan: SubscriptionPlan | null;
  currentBillingCycle: BillingCycle | null;
  currentStatus: SubscriptionStatus | null;
  currentPeriodEnd: string | null;
  plan: SubscriptionPlan;
  preview: SubscriptionChangePreview;
  applyImmediately: boolean;
  switchingTiming: boolean;
  submitting: boolean;
  scheduledChange: ScheduledSubscriptionChange | null;
  onBack: () => void;
  onChangeTiming: (applyImmediately: boolean) => void;
  onContinue: () => void;
  zIndexClass?: string;
}

const QUOTA_LABELS: Record<string, string> = {
  MAX_AGENTS: "Active teammates",
  MAX_CHANNELS: "Connected channels",
  MAX_TEAM_INBOXES: "Team inboxes",
  MAX_BRANDS: "Brands",
  MAX_KB_SIZE_MB: "Knowledge storage",
};

function readableDate(value: string | null): string {
  if (!value) return "the end of your current billing period";
  return new Intl.DateTimeFormat(undefined, { dateStyle: "long" }).format(
    new Date(value),
  );
}

function money(amountMinor: number, currency: string): string {
  const zeroDecimal = ["VND", "JPY", "KRW"].includes(currency.toUpperCase());
  return new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency,
    maximumFractionDigits: zeroDecimal ? 0 : 2,
  }).format(zeroDecimal ? amountMinor : amountMinor / 100);
}

function cycleLabel(cycle: BillingCycle): string {
  return cycle === "ANNUAL" ? "Annual" : "Monthly";
}

function actionLabel(action: string): string {
  const labels: Record<string, string> = {
    CONVERT_TRIAL_TO_PAID: "Start paid subscription",
    REACTIVATE_SUBSCRIPTION: "Reactivate subscription",
    RETRY_PAYMENT: "Recover subscription",
    RESUME_SUBSCRIPTION: "Resume subscription",
    CHANGE_BILLING_CYCLE: "Change billing period",
    RENEW_EARLY: "Renew for the next period",
    UPGRADE: "Upgrade plan",
    DOWNGRADE: "Schedule plan change",
  };
  return labels[action] ?? "Review plan change";
}

export function BillingCheckoutReview({
  currentPlan,
  currentBillingCycle,
  currentStatus,
  currentPeriodEnd,
  plan,
  preview,
  applyImmediately,
  switchingTiming,
  submitting,
  scheduledChange,
  onBack,
  onChangeTiming,
  onContinue,
  zIndexClass = "z-[70]",
}: BillingCheckoutReviewProps) {
  const [confirmDowngradeOpen, setConfirmDowngradeOpen] = useState(false);
  const [downgradeAcknowledged, setDowngradeAcknowledged] = useState(false);
  const pricing = preview.pricing ?? null;
  const hasCheckoutPricing = !preview.checkoutRequired || Boolean(pricing);
  const subtotal = pricing?.subtotalMinor ?? 0;
  const currency = pricing?.currency ?? "VND";
  const discount = pricing?.discountMinor ?? 0;
  const discountPercent = pricing?.discountPercent ?? 0;
  const tax = pricing?.taxMinor ?? 0;
  const taxPercent = pricing?.taxPercent ?? 0;
  const total = preview.checkoutRequired ? (pricing?.totalMinor ?? 0) : 0;
  const currentPrice =
    currentBillingCycle === preview.billingCycle
      ? currentPlan?.prices.find(
          (candidate) => candidate.billingCycle === currentBillingCycle,
        )
      : undefined;

  const tierConfig = PLAN_TIER_CONFIGS[plan.code];
  const curatedFeatures =
    tierConfig?.curatedFeatures ??
    Object.entries(plan.features)
      .filter(([, enabled]) => enabled)
      .slice(0, 6)
      .map(([k]) => ({
        key: k,
        label: PLAN_FEATURE_LABELS[k] ?? k,
      }));
  const quotas = Object.entries(plan.quotas).filter(([key]) => QUOTA_LABELS[key]);
  const effectiveText = preview.effectiveImmediately
    ? "Your new access starts as soon as payment succeeds."
    : preview.action === "DOWNGRADE"
      ? `Your current plan stays active until ${readableDate(currentPeriodEnd)}.`
      : `This purchase starts after your current period ends on ${readableDate(currentPeriodEnd)}.`;

  return (
    <div
      role="dialog"
      aria-modal="true"
      aria-labelledby="checkout-review-title"
      className={`fixed inset-0 ${zIndexClass} flex items-center justify-center bg-black/80 p-4 backdrop-blur-md`}
    >
      <div className="flex max-h-[90vh] w-full max-w-3xl flex-col overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] text-white shadow-[0_24px_64px_rgba(0,0,0,0.7)]">
        {/* Modal Header */}
        <header className="flex items-start justify-between gap-4 border-b border-[#1f212e]/80 px-6 py-4">
          <div className="flex items-start gap-3">
            <button
              type="button"
              onClick={onBack}
              disabled={submitting}
              aria-label="Back to plans"
              className="mt-0.5 inline-flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white transition hover:bg-white/10 disabled:opacity-50 cursor-pointer"
            >
              <ArrowLeft className="h-4 w-4 text-white" />
            </button>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h1
                  id="checkout-review-title"
                  className="text-base font-bold tracking-tight text-white"
                >
                  Review what changes before you pay
                </h1>
                <span className="rounded-full border border-indigo-400/30 bg-indigo-500/15 px-2.5 py-0.5 text-[10px] font-semibold text-indigo-300">
                  {actionLabel(preview.action)}
                </span>
              </div>
              <p className="mt-1 text-xs text-slate-400">
                Confirm the plan, billing cycle, and effective timing. No order is created until you continue.
              </p>
            </div>
          </div>

          <div className="flex items-center gap-2">
            <span className="hidden items-center gap-1.5 rounded-lg border border-white/10 bg-[#161822] px-2.5 py-1 text-[11px] font-medium text-slate-300 sm:inline-flex">
              <ShieldCheck className="h-3.5 w-3.5 text-white" />
              Verified pricing
            </span>
            <button
              type="button"
              onClick={onBack}
              disabled={submitting}
              aria-label="Close"
              className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/5 hover:text-white disabled:opacity-50 cursor-pointer"
            >
              <X className="h-4 w-4 text-white" />
            </button>
          </div>
        </header>

        {/* Modal Body */}
        <div className="grid gap-5 overflow-y-auto px-6 py-5 lg:grid-cols-[1.25fr_1fr]">
          {/* Left Column: Plan Transition, Timing, Limits & Highlights */}
          <div className="space-y-4">
            {/* Plan Transition Box */}
            <div className="rounded-xl border border-white/10 bg-[#161822] p-4">
              <p className="text-[11px] font-medium text-slate-400">Plan change</p>
              <div className="mt-2 flex flex-wrap items-center gap-2.5 text-sm font-bold">
                <span className="text-slate-400">
                  {currentPlan?.name ?? "No active plan"}
                </span>
                <ArrowRight className="h-3.5 w-3.5 text-white" />
                <span className="text-white">{plan.name}</span>
                <span className="rounded-full border border-white/15 bg-white/10 px-2 py-0.5 text-[10px] font-semibold text-white">
                  {cycleLabel(preview.billingCycle)}
                </span>
              </div>
              <p className="mt-2 text-xs leading-5 text-slate-400">
                {tierConfig?.subtitle ?? plan.description}
              </p>
            </div>

            {/* Upgrade Timing Selector */}
            {preview.action === "UPGRADE" && currentStatus === "ACTIVE" && (
              <div className="rounded-xl border border-white/10 bg-[#161822] p-4">
                <h2 className="text-xs font-semibold text-white">
                  When should it start?
                </h2>
                <div className="mt-3 grid gap-2.5 sm:grid-cols-2">
                  <button
                    type="button"
                    disabled={switchingTiming || submitting}
                    onClick={() => onChangeTiming(true)}
                    className={`rounded-xl border p-3 text-left transition cursor-pointer ${
                      applyImmediately
                        ? "border-indigo-500/50 bg-[#12131a]"
                        : "border-white/10 bg-[#12131a]/50 hover:border-white/20"
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-white">
                        After payment
                      </span>
                      {applyImmediately && (
                        <Check className="h-3.5 w-3.5 text-white" />
                      )}
                    </div>
                    <span className="mt-1 block text-[11px] leading-4 text-slate-400">
                      Unlock the new plan as soon as payment succeeds.
                    </span>
                  </button>
                  <button
                    type="button"
                    disabled={
                      switchingTiming || submitting || Boolean(scheduledChange)
                    }
                    onClick={() => onChangeTiming(false)}
                    className={`rounded-xl border p-3 text-left transition cursor-pointer disabled:cursor-not-allowed disabled:opacity-50 ${
                      !applyImmediately
                        ? "border-indigo-500/50 bg-[#12131a]"
                        : "border-white/10 bg-[#12131a]/50 hover:border-white/20"
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-semibold text-white">
                        Next period
                      </span>
                      {!applyImmediately && (
                        <Check className="h-3.5 w-3.5 text-white" />
                      )}
                    </div>
                    <span className="mt-1 block text-[11px] leading-4 text-slate-400">
                      {scheduledChange
                        ? "A next-period plan is already scheduled."
                        : `Starts ${readableDate(currentPeriodEnd)}.`}
                    </span>
                  </button>
                </div>
              </div>
            )}

            {/* Resource Allowances */}
            <div className="rounded-xl border border-white/10 bg-[#161822] p-4">
              <h2 className="text-xs font-semibold text-white">
                Workspace limits on {plan.name}
              </h2>
              <div className="mt-2.5 divide-y divide-white/6 text-xs">
                {quotas.map(([key, quota]) => (
                  <div
                    key={key}
                    className="flex items-center justify-between py-2"
                  >
                    <span className="text-slate-400">{QUOTA_LABELS[key]}</span>
                    <span className="font-semibold text-white">
                      {formatQuotaHuman(key, quota)}
                    </span>
                  </div>
                ))}
              </div>
            </div>

            {/* Key Capabilities */}
            <div className="rounded-xl border border-white/10 bg-[#161822] p-4">
              <h2 className="text-xs font-semibold text-white">
                Included highlights
              </h2>
              {tierConfig?.inheritedFrom && (
                <p className="mt-1 text-[11px] text-slate-400">
                  Everything in {tierConfig.inheritedFrom}, plus:
                </p>
              )}
              <div className="mt-2.5 grid gap-2 sm:grid-cols-2">
                {curatedFeatures.map((item) => (
                  <div
                    key={item.key}
                    className="flex items-start gap-2 rounded-lg border border-white/8 bg-[#12131a] px-3 py-2 text-xs text-slate-200"
                  >
                    <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-white" />
                    <span>{item.label}</span>
                  </div>
                ))}
              </div>
            </div>
          </div>

          {/* Right Column: Order Summary & Action */}
          <div className="flex flex-col justify-between space-y-4">
            <div className="space-y-4">
              <div className="overflow-hidden rounded-xl border border-white/10 bg-[#161822]">
                <div className="border-b border-white/8 p-4">
                  <p className="text-xs font-medium text-slate-400">
                    Order summary
                  </p>
                  <div className="mt-1.5 flex items-center justify-between">
                    <span className="text-sm font-bold text-white">
                      {plan.name} ({cycleLabel(preview.billingCycle)})
                    </span>
                    <span className="text-sm font-semibold text-white">
                      {!preview.checkoutRequired
                        ? "No payment required"
                        : pricing
                          ? money(subtotal, currency)
                          : "Quote unavailable"}
                    </span>
                  </div>
                </div>

                <dl className="space-y-2.5 border-b border-white/8 p-4 text-xs">
                  {currentPrice && currentPlan?.code !== plan.code && (
                    <div className="flex justify-between gap-4">
                      <dt className="text-slate-400">Current plan price</dt>
                      <dd className="font-medium text-slate-300">
                        {money(
                          currentPrice.totalMinor ?? currentPrice.amountMinor,
                          currentPrice.currency,
                        )}
                      </dd>
                    </div>
                  )}
                  <div className="flex justify-between gap-4">
                    <dt className="text-slate-400">Subtotal</dt>
                    <dd className="font-medium text-white">
                      {money(subtotal, currency)}
                    </dd>
                  </div>
                  {discount > 0 && (
                    <div className="flex justify-between gap-4">
                      <dt className="text-slate-400">
                        Discount{discountPercent > 0 ? ` (${discountPercent}%)` : ""}
                      </dt>
                      <dd className="font-medium text-emerald-400">
                        -{money(discount, currency)}
                      </dd>
                    </div>
                  )}
                  {tax > 0 && (
                    <div className="flex justify-between gap-4">
                      <dt className="text-slate-400">
                        Tax / VAT{taxPercent > 0 ? ` (${taxPercent}%)` : ""}
                      </dt>
                      <dd className="font-medium text-slate-300">
                        +{money(tax, currency)}
                      </dd>
                    </div>
                  )}
                </dl>

                <div className="p-4">
                  <div className="flex items-end justify-between gap-4">
                    <div>
                      <p className="text-xs font-semibold text-white">
                        Due today
                      </p>
                      <p className="mt-0.5 text-[11px] text-slate-400">
                        {!preview.checkoutRequired
                          ? "No payment required"
                          : preview.effectiveImmediately
                            ? "Paid now"
                            : "Prepaid for the next period"}
                      </p>
                    </div>
                    <p className="text-xl font-bold tracking-tight text-white">
                      {hasCheckoutPricing ? money(total, currency) : "Unavailable"}
                    </p>
                  </div>

                  {(() => {
                    const violations = preview.violations ?? [];
                    const blockedByQuota = preview.eligible === false || violations.length > 0;
                    return (
                      <>
                        {blockedByQuota && (
                          <div className="mt-4 rounded-xl border border-red-500/25 bg-red-500/10 p-3.5 text-xs">
                            <div className="flex items-start gap-2 text-red-300">
                              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0 text-red-400" />
                              <div>
                                <p className="font-semibold text-red-200">
                                  Usage exceeds {plan.name} plan limits
                                </p>
                                <p className="mt-0.5 text-[11px] leading-4 text-red-200/80">
                                  Reduce the items below before switching to this plan.
                                </p>
                              </div>
                            </div>
                            {violations.length > 0 && (
                              <ul className="mt-3 space-y-2">
                                {violations.map((v) => {
                                  const manageHref = QUOTA_MANAGE_ROUTES[v.quotaKey];
                                  return (
                                    <li
                                      key={v.quotaKey}
                                      className="flex items-center justify-between gap-2 rounded-lg border border-red-500/20 bg-[#12141c] px-2.5 py-2"
                                    >
                                      <div className="min-w-0">
                                        <p className="font-medium text-white">
                                          {v.label}: {v.currentUsage} / {v.targetLimit} {v.unit}
                                        </p>
                                        <p className="text-[11px] text-red-300">
                                          Reduce by {v.excess} {v.unit}
                                        </p>
                                      </div>
                                      {manageHref && (
                                        <Link
                                          href={manageHref}
                                          className="shrink-0 rounded-md border border-white/10 bg-white/5 px-2.5 py-1 text-[11px] font-semibold text-white transition hover:bg-white/10"
                                        >
                                          Manage
                                        </Link>
                                      )}
                                    </li>
                                  );
                                })}
                              </ul>
                            )}
                          </div>
                        )}

                        <button
                          type="button"
                          disabled={
                            submitting ||
                            switchingTiming ||
                            blockedByQuota ||
                            !hasCheckoutPricing
                          }
                          onClick={() => {
                            if (preview.action === "DOWNGRADE") {
                              setDowngradeAcknowledged(false);
                              setConfirmDowngradeOpen(true);
                              return;
                            }
                            onContinue();
                          }}
                          className="mt-4 inline-flex h-10 w-full items-center justify-center gap-2 rounded-xl bg-indigo-600 px-4 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer"
                        >
                          {submitting && (
                            <Loader2 className="h-4 w-4 animate-spin text-white" />
                          )}
                          {blockedByQuota
                            ? "Reduce usage to continue"
                            : !hasCheckoutPricing
                              ? "Quote unavailable"
                              : preview.checkoutRequired
                                ? "Continue to payment"
                                : "Confirm change"}
                        </button>
                      </>
                    );
                  })()}

                  {preview.checkoutRequired ? (
                    <div className="mt-3 flex items-start gap-2 text-[11px] leading-4 text-slate-400">
                      <CreditCard className="mt-0.5 h-3.5 w-3.5 shrink-0 text-white" />
                      <span>
                        Continues to the configured secure payment provider.
                        NexusHub never stores your banking credentials.
                      </span>
                    </div>
                  ) : (
                    <p className="mt-3 text-[11px] leading-4 text-slate-400">
                      This plan change does not require an immediate payment order.
                    </p>
                  )}
                </div>
              </div>

              <div className="flex items-start gap-3 rounded-xl border border-white/10 bg-[#161822] p-3.5">
                <Clock3 className="mt-0.5 h-4 w-4 shrink-0 text-white" />
                <div>
                  <p className="text-xs font-semibold text-white">
                    When access changes
                  </p>
                  <p className="mt-0.5 text-[11px] leading-4 text-slate-400">
                    {effectiveText}
                  </p>
                </div>
              </div>

              {preview.warnings.map((warning) => (
                <p
                  key={warning}
                  className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-3.5 py-2.5 text-xs leading-5 text-amber-200"
                >
                  {warning}
                </p>
              ))}
            </div>
          </div>
        </div>
      </div>

      {confirmDowngradeOpen && (
        <div
          className="fixed inset-0 z-[80] flex items-center justify-center bg-black/75 p-4 backdrop-blur-sm"
          role="dialog"
          aria-modal="true"
          aria-labelledby="confirm-downgrade-title"
        >
          <div className="w-full max-w-lg overflow-hidden rounded-2xl border border-amber-500/30 bg-[#12141c] shadow-2xl">
            <div className="flex items-start justify-between gap-3 border-b border-white/10 px-5 py-4">
              <div className="flex items-start gap-3">
                <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-amber-500/30 bg-amber-500/15 text-amber-300">
                  <AlertTriangle className="h-4 w-4" />
                </div>
                <div>
                  <h3
                    id="confirm-downgrade-title"
                    className="text-sm font-semibold text-white"
                  >
                    Confirm downgrade to {plan.name}
                  </h3>
                  <p className="mt-0.5 text-xs text-slate-400">
                    Please review how your workspace limits will change once this
                    downgrade is paid and scheduled.
                  </p>
                </div>
              </div>
              <button
                type="button"
                onClick={() => setConfirmDowngradeOpen(false)}
                className="rounded-lg p-1 text-slate-400 transition hover:bg-white/10 hover:text-white cursor-pointer"
                aria-label="Close confirmation"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="space-y-3 px-5 py-4 text-xs leading-5 text-slate-300">
              <div className="rounded-xl border border-amber-500/25 bg-amber-500/10 p-3.5 text-amber-100">
                <p className="font-semibold text-amber-200">
                  New resource limits take effect immediately after payment
                </p>
                <p className="mt-1 text-[11px] leading-4 text-amber-100/85">
                  Once paid and scheduled, creating new teammates, channels, team
                  inboxes, brands, or uploading new knowledge will be capped at{" "}
                  <span className="font-semibold text-white">{plan.name}</span>{" "}
                  limits — even during the remaining days of your current billing
                  period.
                </p>
              </div>

              <ul className="space-y-2 rounded-xl border border-white/10 bg-[#161822] p-3.5 text-[11px] leading-4 text-slate-300">
                <li className="flex items-start gap-2">
                  <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-400" />
                  <span>
                    <strong className="text-white">
                      Current features stay active:
                    </strong>{" "}
                    Your {currentPlan?.name ?? preview.currentPlanCode} features
                    remain available until the end of your current billing period.
                  </span>
                </li>
                <li className="flex items-start gap-2">
                  <ShieldCheck className="mt-0.5 h-3.5 w-3.5 shrink-0 text-indigo-400" />
                  <span>
                    <strong className="text-white">
                      No data will be deleted:
                    </strong>{" "}
                    Existing files and records are never automatically deleted. If
                    knowledge storage exceeds {plan.name} limits when the new
                    period begins, uploads and Fin AI / Copilot retrieval will be
                    paused until you free space or upgrade.
                  </span>
                </li>
              </ul>

              <label className="flex cursor-pointer items-start gap-2.5 rounded-xl border border-white/10 bg-white/[0.03] p-3 text-xs text-slate-200 transition hover:border-white/20">
                <input
                  type="checkbox"
                  checked={downgradeAcknowledged}
                  onChange={(e) => setDowngradeAcknowledged(e.target.checked)}
                  className="mt-0.5 h-4 w-4 shrink-0 rounded border-white/20 bg-[#0d0e14] accent-indigo-600 cursor-pointer"
                />
                <span className="leading-4">
                  I understand and agree that new resource creation will be capped
                  at <strong className="text-white">{plan.name}</strong> limits
                  once this downgrade is paid and scheduled.
                </span>
              </label>
            </div>

            <div className="flex items-center justify-end gap-2.5 border-t border-white/10 bg-[#0e1017] px-5 py-3.5">
              <button
                type="button"
                onClick={() => setConfirmDowngradeOpen(false)}
                className="inline-flex h-9 items-center justify-center rounded-lg border border-white/10 bg-white/5 px-3.5 text-xs font-medium text-slate-200 transition hover:bg-white/10 cursor-pointer"
              >
                Cancel
              </button>
              <button
                type="button"
                disabled={!downgradeAcknowledged || submitting}
                onClick={() => {
                  setConfirmDowngradeOpen(false);
                  onContinue();
                }}
                className="inline-flex h-9 items-center justify-center gap-2 rounded-lg bg-indigo-600 px-4 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer"
              >
                {submitting && (
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-white" />
                )}
                {preview.checkoutRequired
                  ? "Confirm & continue to payment"
                  : "Confirm downgrade"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
