"use client";

import { useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  ArrowLeft,
  ArrowRight,
  ArrowUpRight,
  Check,
  Eye,
  Loader2,
  LockKeyhole,
  X,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  PLAN_FEATURE_LABELS,
  PLAN_FEATURE_MODULES,
  PLAN_TIER_CONFIGS,
  formatQuotaHuman,
} from "@/constants/plan-features";

const QUOTA_LABELS: Record<string, string> = {
  MAX_AGENTS: "Active teammates",
  MAX_CHANNELS: "Connected channels",
  MAX_TEAM_INBOXES: "Team inboxes",
  MAX_BRANDS: "Brands",
  MAX_KB_SIZE_MB: "Knowledge storage",
};
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { ApiError } from "@/services/api";
import {
  subscriptionService,
  type BillingCycle,
  type SubscriptionChangePreview,
  type SubscriptionPlan,
} from "@/services/subscription.service";
import { useAuthStore } from "@/stores/auth-store";

interface PlanUpgradeModalProps {
  featureKey: string;
  onClose: () => void;
  onSuccess?: () => void;
}

function priceLabel(
  plan: SubscriptionPlan,
  cycle: BillingCycle,
): { amount: string; period: string } | null {
  const price = plan.prices.find((item) => item.billingCycle === cycle);
  if (!price) return null;
  const isZeroDecimal = ["VND", "JPY", "KRW"].includes(
    price.currency.toUpperCase(),
  );
  const divisor = isZeroDecimal ? 1 : 100;
  const formatted = new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency: price.currency,
    maximumFractionDigits: 0,
  }).format(price.amountMinor / divisor);

  return {
    amount: formatted,
    period: cycle === "MONTHLY" ? "/tháng" : "/năm",
  };
}

function errorMessage(error: unknown): string {
  return error instanceof ApiError && error.message
    ? error.message
    : "The plan change could not be prepared. Please try again.";
}

export function PlanUpgradeModal({
  featureKey,
  onClose,
  onSuccess,
}: PlanUpgradeModalProps) {
  const tenantId = useActiveWorkspace();
  const tenantRole = useAuthStore((state) => state.user?.tenantRole);
  const { overview, plans, loading, refresh } = useSubscriptionEntitlements();
  const [cycle, setCycle] = useState<BillingCycle>(
    overview?.billingCycle ?? "MONTHLY",
  );
  const [selectedPlan, setSelectedPlan] = useState<SubscriptionPlan | null>(
    null,
  );
  const [detailPlan, setDetailPlan] = useState<SubscriptionPlan | null>(null);
  const [preview, setPreview] = useState<SubscriptionChangePreview | null>(
    null,
  );
  const [working, setWorking] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const featureName = PLAN_FEATURE_LABELS[featureKey] ?? "This feature";
  const isOwner = (tenantRole ?? "").toUpperCase() === "OWNER";

  useEffect(() => {
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape" && !working) {
        if (detailPlan) {
          setDetailPlan(null);
        } else {
          onClose();
        }
      }
    };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [detailPlan, onClose, working]);

  const currentPlan = useMemo(
    () => plans.find((plan) => plan.code === overview?.planCode) ?? null,
    [overview?.planCode, plans],
  );
  const currentQuota = currentPlan?.quotas?.[featureKey];

  const availablePlans = useMemo(() => {
    return [...plans].sort((left, right) => left.tierRank - right.tierRank);
  }, [plans]);

  async function reviewPlan(plan: SubscriptionPlan) {
    if (!tenantId || !isOwner) return;
    setWorking(true);
    setError(null);
    try {
      const nextPreview = await subscriptionService.previewChange(
        tenantId,
        plan.code,
        cycle,
        false,
        true,
      );
      setSelectedPlan(plan);
      setPreview(nextPreview);
    } catch (reviewError) {
      setError(errorMessage(reviewError));
    } finally {
      setWorking(false);
    }
  }

  async function confirmUpgrade() {
    if (!tenantId || !selectedPlan || !preview || !isOwner) return;
    setWorking(true);
    setError(null);
    try {
      await subscriptionService.simulateCheckout(
        tenantId,
        selectedPlan.code,
        preview.billingCycle,
        false,
        true,
      );
      await refresh();
      toast.success(`${selectedPlan.name} is now active for this workspace.`);
      onSuccess?.();
    } catch (upgradeError) {
      const message = errorMessage(upgradeError);
      setError(message);
      toast.error(message);
    } finally {
      setWorking(false);
    }
  }

  return (
    <div className="fixed inset-0 z-[300] flex items-center justify-center bg-black/80 p-4 backdrop-blur-md">
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby="upgrade-plan-title"
        className="flex max-h-[92vh] w-full max-w-5xl flex-col overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] shadow-[0_24px_64px_rgba(0,0,0,0.7)]"
      >
        {/* Header */}
        <header className="flex items-center justify-between border-b border-[#1f212e]/80 px-6 py-4">
          <div className="flex items-center gap-3">
            {detailPlan ? (
              <button
                type="button"
                onClick={() => setDetailPlan(null)}
                className="inline-flex h-9 items-center gap-1.5 rounded-xl border border-white/10 bg-[#161822] px-3 text-xs font-medium text-white transition hover:bg-white/10 cursor-pointer"
                aria-label="Back to all plans"
              >
                <ArrowLeft className="h-3.5 w-3.5 text-white" />
                Back to all plans
              </button>
            ) : (
              <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white">
                <LockKeyhole className="h-5 w-5 text-white" />
              </div>
            )}
            <div>
              {detailPlan ? (
                <>
                  <div className="flex items-center gap-2">
                    <h2
                      id="upgrade-plan-title"
                      className="text-base font-bold text-white"
                    >
                      {detailPlan.name} Plan Details
                    </h2>
                    {detailPlan.code === overview?.planCode ? (
                      <span className="rounded-full border border-white/15 bg-white/10 px-2 py-0.5 text-[10px] font-medium text-slate-300">
                        Current
                      </span>
                    ) : PLAN_TIER_CONFIGS[detailPlan.code]?.isPopular ? (
                      <span className="rounded-full border border-indigo-400/30 bg-indigo-500/15 px-2 py-0.5 text-[10px] font-semibold text-indigo-300">
                        Popular
                      </span>
                    ) : null}
                  </div>
                  <p className="text-xs text-slate-400">
                    {PLAN_TIER_CONFIGS[detailPlan.code]?.subtitle ??
                      detailPlan.description}
                  </p>
                </>
              ) : (
                <>
                  <h2
                    id="upgrade-plan-title"
                    className="text-base font-semibold text-white"
                  >
                    Unlock {featureName}
                  </h2>
                  <p className="text-xs text-slate-400">
                    {featureName} is not included in your current plan (
                    {overview?.planName ?? "Essential"}). Select an upgraded
                    plan below.
                  </p>
                </>
              )}
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            disabled={working}
            aria-label="Close"
            className="rounded-lg p-2 text-slate-400 transition hover:bg-white/5 hover:text-white disabled:opacity-50 cursor-pointer"
          >
            <X className="h-4 w-4 text-white" />
          </button>
        </header>

        {/* Content Body */}
        <div className="overflow-y-auto px-6 py-5">
          {detailPlan ? (
            <div className="space-y-5">
              {/* Price & Quick Action Strip */}
              {(() => {
                const detailPrice = priceLabel(detailPlan, cycle);
                const isCurrent = detailPlan.code === overview?.planCode;
                const candidateQuota = detailPlan.quotas?.[featureKey];
                const improvesQuota =
                  Boolean(candidateQuota) &&
                  (Boolean(candidateQuota?.unlimited) ||
                    (!currentQuota?.unlimited &&
                      candidateQuota?.limit != null &&
                      (currentQuota?.limit == null ||
                        candidateQuota.limit > currentQuota.limit)));
                const includesFeature = featureKey.startsWith("MAX_")
                  ? improvesQuota
                  : Boolean(detailPlan.features[featureKey]);
                const isUpgrade =
                  !currentPlan || detailPlan.tierRank > currentPlan.tierRank;
                const canChoose =
                  isOwner && includesFeature && !isCurrent && isUpgrade;

                return (
                  <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-[#161822] p-4">
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="text-xs text-slate-400">
                          {cycle === "ANNUAL"
                            ? "Annual billing"
                            : "Monthly billing"}
                        </span>
                        {cycle === "ANNUAL" && (
                          <span className="rounded bg-white/10 px-1.5 py-0.2 text-[10px] font-semibold text-white">
                            Save 20%
                          </span>
                        )}
                      </div>
                      <p className="mt-0.5 text-xl font-bold tracking-tight text-white">
                        {detailPrice
                          ? `${detailPrice.amount}${detailPrice.period}`
                          : "Standard catalog pricing"}
                      </p>
                    </div>
                    <button
                      type="button"
                      disabled={!canChoose || working}
                      onClick={() => {
                        const target = detailPlan;
                        setDetailPlan(null);
                        void reviewPlan(target);
                      }}
                      className={`inline-flex h-9 items-center justify-center gap-2 rounded-xl px-4 text-xs font-semibold transition cursor-pointer disabled:cursor-not-allowed ${
                        canChoose
                          ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20"
                          : "border border-white/10 bg-white/5 text-slate-500"
                      }`}
                    >
                      {isCurrent
                        ? "Current plan"
                        : !includesFeature
                          ? "Not in this tier"
                          : !isUpgrade
                            ? "Lower tier"
                            : `Upgrade to ${detailPlan.name}`}
                    </button>
                  </div>
                );
              })()}

              {/* Core Resource Quotas */}
              <div>
                <h4 className="text-xs font-semibold text-slate-300">
                  Resource limits
                </h4>
                <div className="mt-2 grid grid-cols-2 gap-2 sm:grid-cols-5">
                  {Object.entries(detailPlan.quotas).map(([key, quota]) => (
                    <div
                      key={key}
                      className={`flex flex-col justify-between rounded-xl border px-3 py-2.5 ${
                        key === featureKey
                          ? "border-indigo-500/40 bg-[#161822] text-white"
                          : "border-white/10 bg-[#161822] text-slate-200"
                      }`}
                    >
                      <span className="text-[11px] text-slate-400">
                        {QUOTA_LABELS[key] ?? key}
                      </span>
                      <span className="mt-1 text-xs font-semibold text-white">
                        {formatQuotaHuman(key, quota)}
                      </span>
                    </div>
                  ))}
                </div>
              </div>

              {/* Page Access & Module Capabilities */}
              <div className="space-y-3">
                <div>
                  <h4 className="text-xs font-semibold text-slate-300">
                    Page access &amp; capabilities
                  </h4>
                  <p className="mt-0.5 text-[11px] text-slate-400">
                    Workspace pages included in {detailPlan.name} and the tools unlocked inside each page.
                  </p>
                </div>

                <div className="space-y-3">
                  {PLAN_FEATURE_MODULES.map((group) => {
                    const hasPageGate = Boolean(group.pageFeatureKey);
                    const pageIncluded = group.pageFeatureKey
                      ? Boolean(detailPlan.features[group.pageFeatureKey])
                      : true;
                    const sortedItems = [...group.items].sort((a, b) => {
                      const aEnabled = Boolean(detailPlan.features[a.key]);
                      const bEnabled = Boolean(detailPlan.features[b.key]);
                      return Number(bEnabled) - Number(aEnabled);
                    });

                    return (
                      <section
                        key={group.id}
                        className="overflow-hidden rounded-xl border border-white/10 bg-[#161822]"
                      >
                        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/8 px-4 py-3">
                          <div>
                            <h5 className="text-xs font-semibold text-white">{group.title}</h5>
                            <p className="mt-0.5 text-[11px] text-slate-400">{group.description}</p>
                          </div>
                          {hasPageGate && (
                            pageIncluded ? (
                              <span className="inline-flex items-center gap-1.5 rounded-md border border-white/15 bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white">
                                <Check className="h-3 w-3 text-white" />
                                {group.pageLabel} included
                              </span>
                            ) : (
                              <span className="inline-flex items-center rounded-md border border-white/5 bg-white/[0.03] px-2.5 py-1 text-[11px] text-slate-500">
                                {group.pageLabel} not in plan
                              </span>
                            )
                          )}
                        </div>

                        <div className="grid gap-2 p-3.5 sm:grid-cols-2">
                          {sortedItems.map((item) => {
                            const enabled = Boolean(detailPlan.features[item.key]);
                            const isTarget = item.key === featureKey;
                            return (
                              <div
                                key={item.key}
                                className={`flex items-start gap-2.5 rounded-lg border px-3 py-2.5 transition ${
                                  enabled
                                    ? isTarget
                                      ? "border-indigo-500/40 bg-[#12131a] text-white"
                                      : "border-white/10 bg-[#12131a] text-white"
                                    : "border-white/5 bg-[#12131a]/40 text-slate-500"
                                }`}
                              >
                                {enabled ? (
                                  <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-white" />
                                ) : (
                                  <span className="mt-0.5 inline-flex h-3.5 w-3.5 shrink-0 items-center justify-center text-xs text-slate-600">
                                    —
                                  </span>
                                )}
                                <div className="min-w-0 flex-1">
                                  <div className="flex flex-wrap items-center gap-1.5">
                                    <span className={`text-xs font-medium ${enabled ? "text-white" : "text-slate-500"}`}>
                                      {item.label}
                                    </span>
                                    {item.isPageAccess && (
                                      <span
                                        className={`rounded px-1.5 py-0.2 text-[10px] font-medium ${
                                          enabled
                                            ? "bg-white/10 text-slate-200"
                                            : "bg-white/[0.03] text-slate-600"
                                        }`}
                                      >
                                        Page
                                      </span>
                                    )}
                                    {isTarget && enabled && (
                                      <span className="rounded border border-indigo-400/30 bg-indigo-500/15 px-1.5 py-0.2 text-[10px] font-medium text-indigo-300">
                                        Requested feature
                                      </span>
                                    )}
                                  </div>
                                  <p className={`mt-0.5 text-[11px] leading-4 ${enabled ? "text-slate-400" : "text-slate-600"}`}>
                                    {item.hint}
                                  </p>
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      </section>
                    );
                  })}
                </div>
              </div>
            </div>
          ) : (
            <>
              {/* Controls Bar: Current status + Billing toggle */}
              <div className="mb-5 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/8 bg-[#161822] px-4 py-2.5">
                <div className="flex items-center gap-2 text-xs">
                  <span className="text-slate-400">
                    Current workspace plan:
                  </span>
                  <span className="font-semibold text-white">
                    {overview?.planName ?? "Essential"}
                  </span>
                </div>

                <div className="flex items-center gap-2">
                  <div className="inline-flex items-center rounded-lg border border-white/10 bg-[#0d0e12] p-1 text-xs">
                    <button
                      type="button"
                      onClick={() => {
                        setCycle("MONTHLY");
                        setSelectedPlan(null);
                        setPreview(null);
                      }}
                      className={`rounded-md px-3 py-1 font-medium transition cursor-pointer ${
                        cycle === "MONTHLY"
                          ? "bg-indigo-600 text-white shadow-sm"
                          : "text-slate-400 hover:text-white"
                      }`}
                    >
                      Monthly
                    </button>
                    <button
                      type="button"
                      onClick={() => {
                        setCycle("ANNUAL");
                        setSelectedPlan(null);
                        setPreview(null);
                      }}
                      className={`flex items-center gap-1.5 rounded-md px-3 py-1 font-medium transition cursor-pointer ${
                        cycle === "ANNUAL"
                          ? "bg-indigo-600 text-white shadow-sm"
                          : "text-slate-400 hover:text-white"
                      }`}
                    >
                      <span>Annual</span>
                      <span className="rounded bg-white/10 px-1 py-0.2 text-[10px] font-semibold text-white">
                        -20%
                      </span>
                    </button>
                  </div>
                </div>
              </div>

              {error && (
                <div className="mb-4 rounded-xl border border-rose-500/20 bg-rose-500/10 px-4 py-3 text-xs leading-5 text-rose-300">
                  {error}
                </div>
              )}

              {loading ? (
                <div className="flex min-h-56 items-center justify-center text-sm text-slate-400">
                  <Loader2 className="mr-2 h-4 w-4 animate-spin text-white" />{" "}
                  Loading available plans…
                </div>
              ) : availablePlans.length === 0 ? (
                <div className="rounded-xl border border-white/10 bg-[#161822] p-6 text-center text-sm text-slate-300">
                  No higher plan currently includes {featureName}. Please
                  contact support for custom plans.
                </div>
              ) : (
                <div className="grid gap-4 lg:grid-cols-3">
                  {availablePlans.map((plan) => {
                    const selected = selectedPlan?.code === plan.code;
                    const isCurrent = plan.code === overview?.planCode;
                    const candidateQuota = plan.quotas?.[featureKey];
                    const improvesQuota =
                      Boolean(candidateQuota) &&
                      (Boolean(candidateQuota?.unlimited) ||
                        (!currentQuota?.unlimited &&
                          candidateQuota?.limit != null &&
                          (currentQuota?.limit == null ||
                            candidateQuota.limit > currentQuota.limit)));
                    const includesFeature = featureKey.startsWith("MAX_")
                      ? improvesQuota
                      : Boolean(plan.features[featureKey]);
                    const isUpgrade =
                      !currentPlan || plan.tierRank > currentPlan.tierRank;
                    const canChoose =
                      isOwner && includesFeature && !isCurrent && isUpgrade;
                    const price = priceLabel(plan, cycle);
                    const tierConfig = PLAN_TIER_CONFIGS[plan.code];
                    const isPopular = tierConfig?.isPopular && !isCurrent;

                    // Feature items for this card
                    const curated =
                      tierConfig?.curatedFeatures ??
                      Object.entries(plan.features)
                        .filter(([, enabled]) => enabled)
                        .slice(0, 5)
                        .map(([k]) => ({
                          key: k,
                          label: PLAN_FEATURE_LABELS[k] ?? k,
                        }));

                    return (
                      <article
                        key={plan.code}
                        className={`relative flex flex-col rounded-2xl border p-5 transition ${
                          selected
                            ? "border-indigo-500 bg-[#161822] shadow-[0_0_24px_rgba(99,102,241,0.2)]"
                            : isCurrent
                              ? "border-white/10 bg-[#12131a]"
                              : isPopular
                                ? "border-indigo-500/40 bg-[#161822]"
                                : "border-white/10 bg-[#161822] hover:border-white/20"
                        }`}
                      >
                        {/* Top status tag */}
                        <div className="mb-3 flex items-center justify-between gap-2">
                          <div className="flex items-center gap-2">
                            <h3 className="text-base font-bold text-white">
                              {plan.name}
                            </h3>
                            {isCurrent && (
                              <span className="rounded-full border border-white/15 bg-white/10 px-2 py-0.5 text-[10px] font-medium text-slate-300">
                                Current
                              </span>
                            )}
                            {isPopular && (
                              <span className="rounded-full border border-indigo-400/30 bg-indigo-500/15 px-2 py-0.5 text-[10px] font-semibold text-indigo-300">
                                Popular
                              </span>
                            )}
                          </div>
                        </div>

                        <p className="min-h-8 text-xs leading-5 text-slate-400">
                          {tierConfig?.subtitle ?? plan.description}
                        </p>

                        {/* Feature Unlock Banner if this plan solves the locked feature (without sparkles icon) */}
                        {includesFeature && !isCurrent ? (
                          <div className="mt-3 rounded-lg border border-indigo-500/30 bg-indigo-500/10 px-2.5 py-1.5 text-[11px] font-medium text-slate-200">
                            <span>Unlocks {featureName}</span>
                          </div>
                        ) : !includesFeature && !isCurrent ? (
                          <div className="mt-3 rounded-lg border border-white/5 bg-white/[0.02] px-2.5 py-1.5 text-[11px] text-slate-500">
                            <span>Does not include {featureName}</span>
                          </div>
                        ) : null}

                        {/* Price Block */}
                        <div className="mt-4 border-t border-white/8 pt-3 pb-3">
                          {price ? (
                            <div className="flex items-baseline gap-1">
                              <span className="text-2xl font-bold tracking-tight text-white">
                                {price.amount}
                              </span>
                              <span className="text-xs text-slate-400">
                                {price.period}
                              </span>
                            </div>
                          ) : (
                            <div className="text-xs text-slate-400 font-medium">
                              Standard catalog pricing
                            </div>
                          )}
                        </div>

                        {/* Core Resource Metrics */}
                        <div className="rounded-xl border border-white/5 bg-[#12131a] p-2.5 space-y-1.5 text-[11px]">
                          <div className="flex items-center justify-between text-slate-400">
                            <span>Team inboxes</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_TEAM_INBOXES",
                                plan.quotas?.MAX_TEAM_INBOXES,
                              )}
                            </span>
                          </div>
                          <div className="flex items-center justify-between text-slate-400">
                            <span>Teammates</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_AGENTS",
                                plan.quotas?.MAX_AGENTS,
                              )}
                            </span>
                          </div>
                          <div className="flex items-center justify-between text-slate-400">
                            <span>Brands</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_BRANDS",
                                plan.quotas?.MAX_BRANDS,
                              )}
                            </span>
                          </div>
                          <div className="flex items-center justify-between text-slate-400">
                            <span>Storage</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_KB_SIZE_MB",
                                plan.quotas?.MAX_KB_SIZE_MB,
                              )}
                            </span>
                          </div>
                        </div>

                        {/* Feature List */}
                        <div className="mt-4 flex-1 space-y-2">
                          {tierConfig?.inheritedFrom && (
                            <p className="text-[11px] font-medium text-slate-400">
                              Everything in {tierConfig.inheritedFrom}, plus:
                            </p>
                          )}
                          {curated.map((item) => {
                            const isTargetFeature = item.key === featureKey;
                            return (
                              <div
                                key={item.key}
                                className={`flex items-start gap-2 text-xs ${
                                  isTargetFeature
                                    ? "font-semibold text-white"
                                    : "text-slate-300"
                                }`}
                              >
                                <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-white" />
                                <span>{item.label}</span>
                              </div>
                            );
                          })}
                        </div>

                        {/* Card Action Buttons */}
                        <div className="mt-5 flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => setDetailPlan(plan)}
                            className="inline-flex h-9.5 items-center justify-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3 text-xs font-medium text-slate-200 transition hover:bg-white/10 cursor-pointer"
                          >
                            <Eye className="h-3.5 w-3.5 text-white" />
                            Details
                          </button>
                          <button
                            type="button"
                            disabled={!canChoose || working}
                            onClick={() => void reviewPlan(plan)}
                            className={`inline-flex h-9.5 flex-1 items-center justify-center gap-1.5 rounded-xl px-4 text-xs font-semibold transition cursor-pointer disabled:cursor-not-allowed ${
                              isCurrent
                                ? "border border-white/10 bg-white/5 text-slate-400"
                                : !includesFeature
                                  ? "border border-white/5 bg-white/[0.02] text-slate-500"
                                  : selected
                                    ? "bg-indigo-500 text-white hover:bg-indigo-400"
                                    : isPopular
                                      ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/25"
                                      : "bg-white text-slate-900 hover:bg-slate-100"
                            }`}
                          >
                            {working && selected ? (
                              <Loader2 className="h-4 w-4 animate-spin text-white" />
                            ) : isCurrent ? (
                              "Current plan"
                            ) : !includesFeature ? (
                              "Not in this tier"
                            ) : !isUpgrade ? (
                              "Lower tier"
                            ) : (
                              `Upgrade to ${plan.name}`
                            )}
                          </button>
                        </div>
                      </article>
                    );
                  })}
                </div>
              )}

              {!isOwner && (
                <p className="mt-4 rounded-xl border border-amber-500/20 bg-amber-500/8 px-4 py-3 text-xs leading-5 text-amber-200">
                  Only a workspace owner can upgrade or change the subscription
                  plan. Please ask an owner to complete this upgrade.
                </p>
              )}

              {/* Checkout Preview Strip */}
              {preview && selectedPlan && (
                <div className="mt-5 border-t border-white/8 pt-4">
                  <div className="flex flex-col gap-4 rounded-2xl border border-white/10 bg-[#161822] p-4 sm:flex-row sm:items-center sm:justify-between shadow-lg">
                    <div>
                      <div className="flex items-center gap-2">
                        <span className="text-xs font-semibold text-slate-300">
                          {overview?.planName ?? "Current"}
                        </span>
                        <ArrowRight className="h-3.5 w-3.5 text-white" />
                        <span className="text-xs font-bold text-white">
                          {selectedPlan.name} (
                          {preview.billingCycle.toLowerCase()})
                        </span>
                      </div>
                      <p className="mt-1 text-xs text-slate-400">
                        {preview.effectiveImmediately
                          ? `Access to ${featureName} will be granted immediately upon confirmation.`
                          : "The plan and features will apply at the start of your next billing period."}
                      </p>
                      {preview.warnings.map((warning) => (
                        <p
                          key={warning}
                          className="mt-1 text-xs text-amber-300"
                        >
                          {warning}
                        </p>
                      ))}
                    </div>
                    <button
                      type="button"
                      disabled={working}
                      onClick={() => void confirmUpgrade()}
                      className="inline-flex h-9.5 shrink-0 items-center justify-center gap-2 rounded-xl bg-indigo-600 px-5 text-xs font-semibold text-white transition hover:bg-indigo-500 disabled:opacity-50 shadow-md shadow-indigo-600/30 cursor-pointer"
                    >
                      {working && (
                        <Loader2 className="h-4 w-4 animate-spin text-white" />
                      )}
                      Confirm &amp; activate {selectedPlan.name}
                    </button>
                  </div>
                </div>
              )}
            </>
          )}
        </div>

        {/* Footer */}
        <footer className="flex flex-wrap items-center justify-between gap-3 border-t border-[#1f212e]/80 bg-[#0d0e12]/60 px-6 py-3">
          <span className="text-xs text-slate-400">
            Need to compare usage quotas or manage billing settings?
          </span>
          <Link
            href="/dashboard/settings?tab=subscription"
            onClick={onClose}
            className="inline-flex items-center gap-1.5 text-xs font-medium text-slate-200 transition hover:text-white"
          >
            <span>Manage in Billing settings</span>
            <ArrowUpRight className="h-3.5 w-3.5 text-white" />
          </Link>
        </footer>
      </div>
    </div>
  );
}
