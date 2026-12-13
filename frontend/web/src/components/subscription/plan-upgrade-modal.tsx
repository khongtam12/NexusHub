"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  ArrowLeft,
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
import { BillingCheckoutReview } from "@/features/dashboard/settings/components/subscription/billing-checkout-review";
import { BillingPaymentStatus } from "@/features/dashboard/settings/components/subscription/billing-payment-status";
import { getBillingErrorMessage, isPriceChangedError } from "@/lib/billing-error";

const QUOTA_LABELS: Record<string, string> = {
  MAX_AGENTS: "Active teammates",
  MAX_CHANNELS: "Connected channels",
  MAX_TEAM_INBOXES: "Team inboxes",
  MAX_BRANDS: "Brands",
  MAX_KB_SIZE_MB: "Knowledge storage",
};
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import {
  subscriptionService,
  type BillingCycle,
  type BillingOrder,
  type SubscriptionChangePreview,
  type SubscriptionOverview,
  type SubscriptionPlan,
} from "@/services/subscription.service";
import { useAuthStore } from "@/stores/auth-store";

interface PlanUpgradeModalProps {
  featureKey: string;
  onClose: () => void;
  onSuccess?: () => void;
}

function formatMoneyMinor(amountMinor: number, currency: string): string {
  const isZeroDecimal = ["VND", "JPY", "KRW"].includes(currency.toUpperCase());
  const divisor = isZeroDecimal ? 1 : 100;
  return new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency,
    maximumFractionDigits: 0,
  }).format(amountMinor / divisor);
}

function priceLabel(
  plan: SubscriptionPlan,
  cycle: BillingCycle,
): {
  amount: string;
  baseAmount: string | null;
  discountPercent: number;
  taxPercent: number;
  period: string;
} | null {
  const price = plan.prices.find((item) => item.billingCycle === cycle);
  if (!price) return null;
  const totalMinor = price.totalMinor ?? price.amountMinor;
  const hasDiscount = (price.discountMinor ?? 0) > 0;

  return {
    amount: formatMoneyMinor(totalMinor, price.currency),
    baseAmount: hasDiscount
      ? formatMoneyMinor(price.amountMinor, price.currency)
      : null,
    discountPercent: hasDiscount ? (price.discountPercent ?? 0) : 0,
    taxPercent: price.taxPercent ?? 0,
    period: cycle === "MONTHLY" ? "/month" : "/year",
  };
}

function computeAnnualSavePercent(plans: SubscriptionPlan[]): number {
  let maxSave = 0;
  for (const plan of plans) {
    const monthly = plan.prices.find((p) => p.billingCycle === "MONTHLY");
    const annual = plan.prices.find(
      (p) => p.billingCycle === "ANNUAL" && (!monthly || p.currency === monthly.currency),
    );
    if (!monthly || !annual) continue;
    const monthlyTotal = monthly.totalMinor ?? monthly.amountMinor;
    const annualTotal = annual.totalMinor ?? annual.amountMinor;
    if (monthlyTotal <= 0 || annualTotal <= 0) continue;
    const pct = Math.round((1 - annualTotal / (monthlyTotal * 12)) * 100);
    if (pct > maxSave) maxSave = pct;
  }
  return maxSave;
}

function effectiveStatus(
  overview: SubscriptionOverview | null,
): SubscriptionOverview["status"] | null {
  if (!overview) return null;
  if (
    overview.status === "TRIAL" &&
    overview.trialEndsAt &&
    new Date(overview.trialEndsAt).getTime() <= Date.now()
  ) {
    return "EXPIRED";
  }
  return overview.status;
}

export function PlanUpgradeModal({
  featureKey,
  onClose,
  onSuccess,
}: PlanUpgradeModalProps) {
  const tenantId = useActiveWorkspace();
  const tenantRole = useAuthStore((state) => state.user?.tenantRole);
  const { overview, plans, loading, refresh, isExpiredRecovery } = useSubscriptionEntitlements();
  const [selectedCycle, setSelectedCycle] = useState<BillingCycle | null>(null);
  const [selectedPlan, setSelectedPlan] = useState<SubscriptionPlan | null>(
    null,
  );
  const [detailPlan, setDetailPlan] = useState<SubscriptionPlan | null>(null);
  const [preview, setPreview] = useState<SubscriptionChangePreview | null>(
    null,
  );
  const [applyImmediately, setApplyImmediately] = useState(true);
  const [switchingTiming, setSwitchingTiming] = useState(false);
  const [previewingPlanCode, setPreviewingPlanCode] = useState<string | null>(
    null,
  );
  const [submittingCheckout, setSubmittingCheckout] = useState(false);
  const [checkoutIdempotencyKey, setCheckoutIdempotencyKey] = useState(() =>
    crypto.randomUUID(),
  );
  const [activePaymentOrder, setActivePaymentOrder] =
    useState<BillingOrder | null>(null);
  const [checkingPayment, setCheckingPayment] = useState(false);
  const [cancelingOrder, setCancelingOrder] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const featureName = PLAN_FEATURE_LABELS[featureKey] ?? "This feature";
  const isOwner = (tenantRole ?? "").toUpperCase() === "OWNER";
  const working =
    Boolean(previewingPlanCode) ||
    submittingCheckout ||
    switchingTiming ||
    cancelingOrder;

  useEffect(() => {
    const closeOnEscape = (event: KeyboardEvent) => {
      if (event.key === "Escape" && !working) {
        if (activePaymentOrder) {
          const isPaid =
            activePaymentOrder.status === "PAID" &&
            Boolean(activePaymentOrder.fulfilledAt);
          setActivePaymentOrder(null);
          if (isPaid) {
            onSuccess?.();
          }
        } else if (preview) {
          setPreview(null);
        } else if (detailPlan) {
          setDetailPlan(null);
        } else {
          onClose();
        }
      }
    };
    window.addEventListener("keydown", closeOnEscape);
    return () => window.removeEventListener("keydown", closeOnEscape);
  }, [activePaymentOrder, detailPlan, onClose, onSuccess, preview, working]);

  const currentPlan = useMemo(
    () => plans.find((plan) => plan.code === overview?.planCode) ?? null,
    [overview?.planCode, plans],
  );
  const currentStatus = effectiveStatus(overview);
  const currentQuota = currentPlan?.quotas?.[featureKey];

  const availablePlans = useMemo(() => {
    return [...plans].sort((left, right) => left.tierRank - right.tierRank);
  }, [plans]);

  const defaultCycle: BillingCycle = useMemo(() => {
    const preferred = overview?.billingCycle ?? "MONTHLY";
    const hasPreferred = availablePlans.some((plan) =>
      plan.prices.some((item) => item.billingCycle === preferred),
    );
    if (hasPreferred) return preferred;
    const fallback: BillingCycle =
      preferred === "MONTHLY" ? "ANNUAL" : "MONTHLY";
    const hasFallback = availablePlans.some((plan) =>
      plan.prices.some((item) => item.billingCycle === fallback),
    );
    return hasFallback ? fallback : preferred;
  }, [availablePlans, overview?.billingCycle]);

  const cycle: BillingCycle = selectedCycle ?? defaultCycle;

  const refreshPaymentOrder = useCallback(async () => {
    if (!tenantId || !activePaymentOrder) return;
    setCheckingPayment(true);
    try {
      const nextOrder = await subscriptionService.getOrder(
        tenantId,
        activePaymentOrder.id,
      );
      setActivePaymentOrder(nextOrder);
      if (nextOrder.status === "PAID" && nextOrder.fulfilledAt) {
        toast.success(`${nextOrder.targetPlanName} is now active for this workspace.`);
        await refresh();
      }
    } catch (paymentError) {
      console.error("Could not refresh billing order", paymentError);
    } finally {
      setCheckingPayment(false);
    }
  }, [activePaymentOrder, refresh, tenantId]);

  useEffect(() => {
    if (
      !activePaymentOrder ||
      !["PENDING_PAYMENT", "PROCESSING"].includes(activePaymentOrder.status)
    ) {
      return;
    }
    const timer = window.setInterval(() => void refreshPaymentOrder(), 3_000);
    return () => window.clearInterval(timer);
  }, [activePaymentOrder, refreshPaymentOrder]);

  async function reviewPlan(plan: SubscriptionPlan) {
    if (!tenantId || !isOwner) return;
    setPreviewingPlanCode(plan.code);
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
      setApplyImmediately(nextPreview.effectiveImmediately);
      setCheckoutIdempotencyKey(crypto.randomUUID());
      setPreview(nextPreview);
    } catch (reviewError) {
      setError(
        getBillingErrorMessage(
          reviewError,
          "The plan change could not be prepared. Please try again.",
        ),
      );
    } finally {
      setPreviewingPlanCode(null);
    }
  }

  async function switchUpgradeTiming(nextApplyImmediately: boolean) {
    if (!tenantId || !selectedPlan) return;
    setSwitchingTiming(true);
    setError(null);
    try {
      const nextPreview = await subscriptionService.previewChange(
        tenantId,
        selectedPlan.code,
        cycle,
        false,
        nextApplyImmediately,
      );
      setApplyImmediately(nextApplyImmediately);
      setCheckoutIdempotencyKey(crypto.randomUUID());
      setPreview(nextPreview);
    } catch (timingError) {
      const msg = getBillingErrorMessage(
        timingError,
        "Could not update timing option.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setSwitchingTiming(false);
    }
  }

  async function startCheckout() {
    if (!tenantId || !selectedPlan || !preview || !isOwner) return;
    setSubmittingCheckout(true);
    setError(null);
    try {
      if (!preview.checkoutRequired) {
        await subscriptionService.simulateCheckout(
          tenantId,
          selectedPlan.code,
          preview.billingCycle,
          false,
          applyImmediately,
        );
        await refresh();
        toast.success(`${selectedPlan.name} is now active for this workspace.`);
        setPreview(null);
        onSuccess?.();
        return;
      }

      if (preview.pricing?.totalMinor == null) {
        const msg =
          "A verified price quote could not be loaded. Refresh the review and try again.";
        setError(msg);
        toast.error(msg);
        return;
      }
      const order = await subscriptionService.createOrder(
        tenantId,
        selectedPlan.code,
        preview.billingCycle,
        false,
        applyImmediately,
        checkoutIdempotencyKey,
        preview.pricing.totalMinor,
      );

      if (order.latestPayment?.provider === "MOCK") {
        const paidOrder = await subscriptionService.confirmMockPayment(
          tenantId,
          order.id,
        );
        if (paidOrder.fulfillmentError) {
          throw new Error(paidOrder.fulfillmentError);
        }
      } else if (
        order.latestPayment?.qrUrl ||
        (order.latestPayment?.checkoutUrl &&
          /^https?:\/\//i.test(order.latestPayment.checkoutUrl))
      ) {
        setActivePaymentOrder(order);
        setPreview(null);
        return;
      }

      setPreview(null);
      await refresh();
      toast.success(
        preview.effectiveImmediately
          ? `Payment confirmed. ${selectedPlan.name} is now active.`
          : `Payment confirmed. ${selectedPlan.name} is scheduled for the next period.`,
      );
      onSuccess?.();
    } catch (checkoutError) {
      if (isPriceChangedError(checkoutError) && tenantId && selectedPlan && preview) {
        const message = getBillingErrorMessage(
          checkoutError,
          "Plan pricing was just updated. Please review the updated total before paying.",
        );
        toast.error(message);
        try {
          const refreshedPreview = await subscriptionService.previewChange(
            tenantId,
            selectedPlan.code,
            preview.billingCycle,
            false,
            applyImmediately,
          );
          setPreview(refreshedPreview);
          setCheckoutIdempotencyKey(crypto.randomUUID());
        } catch {
          // Keep current error visible if refresh fails
        }
        return;
      }
      const message = getBillingErrorMessage(
        checkoutError,
        "The payment order could not be created. Please try again.",
      );
      setError(message);
      toast.error(message);
    } finally {
      setSubmittingCheckout(false);
    }
  }

  async function cancelActiveOrder() {
    if (!tenantId || !activePaymentOrder || cancelingOrder) return;
    setCancelingOrder(true);
    setError(null);
    try {
      await subscriptionService.cancelOrder(tenantId, activePaymentOrder.id);
      setActivePaymentOrder(null);
      toast.success("The unpaid order was canceled.");
    } catch (cancelError) {
      const msg = getBillingErrorMessage(
        cancelError,
        "The unpaid order could not be canceled.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setCancelingOrder(false);
    }
  }

  // Step 3: Real QR / payment status modal (reused from Plans & Billing)
  if (activePaymentOrder) {
    const isPaid =
      activePaymentOrder.status === "PAID" &&
      Boolean(activePaymentOrder.fulfilledAt);
    return (
      <BillingPaymentStatus
        order={activePaymentOrder}
        refreshing={checkingPayment}
        canceling={cancelingOrder}
        zIndexClass="z-[310]"
        onCheckAgain={() => void refreshPaymentOrder()}
        onCancelOrder={() => void cancelActiveOrder()}
        onClose={() => {
          setActivePaymentOrder(null);
          if (isPaid) {
            onSuccess?.();
          }
        }}
      />
    );
  }

  // Step 2: Dedicated Checkout Review modal (no hidden bottom strip)
  if (preview && selectedPlan) {
    return (
      <BillingCheckoutReview
        currentPlan={currentPlan}
        currentBillingCycle={overview?.billingCycle ?? null}
        currentStatus={currentStatus}
        currentPeriodEnd={overview?.currentPeriodEnd ?? null}
        plan={selectedPlan}
        preview={preview}
        applyImmediately={applyImmediately}
        switchingTiming={switchingTiming}
        submitting={submittingCheckout}
        scheduledChange={null}
        zIndexClass="z-[310]"
        onBack={() => setPreview(null)}
        onChangeTiming={(next) => void switchUpgradeTiming(next)}
        onContinue={() => void startCheckout()}
      />
    );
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
        <header className="flex flex-wrap items-center justify-between gap-3 border-b border-[#1f212e]/80 px-5 py-3.5">
          <div className="flex items-center gap-3">
            {detailPlan ? (
              <button
                type="button"
                onClick={() => setDetailPlan(null)}
                className="inline-flex h-8.5 items-center gap-1.5 rounded-xl border border-white/10 bg-[#161822] px-3 text-xs font-medium text-white transition hover:bg-white/10 cursor-pointer"
                aria-label="Back to all plans"
              >
                <ArrowLeft className="h-3.5 w-3.5 text-white" />
                Back to all plans
              </button>
            ) : (
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white">
                <LockKeyhole className="h-4.5 w-4.5 text-white" />
              </div>
            )}
            <div>
              {detailPlan ? (
                <>
                  <div className="flex items-center gap-2">
                    <h2
                      id="upgrade-plan-title"
                      className="text-sm font-bold text-white"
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
                    className="text-sm font-semibold text-white"
                  >
                    {isExpiredRecovery
                      ? `Subscription expired — Renew to access ${featureName}`
                      : featureKey.startsWith("MAX_")
                        ? `Plan limit reached — ${featureName}`
                        : `Unlock ${featureName}`}
                  </h2>
                  <p className="text-xs text-slate-400">
                    {isExpiredRecovery ? (
                      <>
                        Your{" "}
                        <span className="font-medium text-slate-200">
                          {overview?.planName ?? "current"}
                        </span>{" "}
                        subscription has expired. Renew or select a plan below to restore access.
                      </>
                    ) : featureKey.startsWith("MAX_") ? (
                      <>
                        Your workspace has reached the{" "}
                        <span className="font-medium text-slate-200">
                          {featureName}
                        </span>{" "}
                        limit for your current or scheduled plan. Free up resources or select a higher plan below.
                      </>
                    ) : (
                      <>
                        Not included in your current plan (
                        <span className="font-medium text-slate-200">
                          {overview?.planName ?? "Essential"}
                        </span>
                        ). Select an upgraded plan to review and pay.
                      </>
                    )}
                  </p>
                </>
              )}
            </div>
          </div>

          <div className="flex items-center gap-2.5">
            {!detailPlan && (
              <div className="inline-flex items-center rounded-lg border border-white/10 bg-[#0d0e12] p-0.5 text-xs">
                <button
                  type="button"
                  onClick={() => {
                    setSelectedCycle("MONTHLY");
                    setSelectedPlan(null);
                    setPreview(null);
                  }}
                  className={`rounded-md px-2.5 py-1 font-medium transition cursor-pointer ${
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
                    setSelectedCycle("ANNUAL");
                    setSelectedPlan(null);
                    setPreview(null);
                  }}
                  className={`flex items-center gap-1 rounded-md px-2.5 py-1 font-medium transition cursor-pointer ${
                    cycle === "ANNUAL"
                      ? "bg-indigo-600 text-white shadow-sm"
                      : "text-slate-400 hover:text-white"
                  }`}
                >
                  <span>Annual</span>
                  {computeAnnualSavePercent(plans) > 0 && (
                    <span className="rounded bg-white/10 px-1 text-[10px] font-semibold text-white">
                      -{computeAnnualSavePercent(plans)}%
                    </span>
                  )}
                </button>
              </div>
            )}
            <button
              type="button"
              onClick={onClose}
              disabled={working}
              aria-label="Close"
              className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/5 hover:text-white disabled:opacity-50 cursor-pointer"
            >
              <X className="h-4 w-4 text-white" />
            </button>
          </div>
        </header>

        {/* Content Body */}
        <div className="overflow-y-auto px-5 py-4">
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
                        {cycle === "ANNUAL" && computeAnnualSavePercent([detailPlan]) > 0 && (
                          <span className="rounded bg-white/10 px-1.5 py-0.2 text-[10px] font-semibold text-white">
                            Save {computeAnnualSavePercent([detailPlan])}%
                          </span>
                        )}
                      </div>
                      <p className="mt-0.5 text-xl font-bold tracking-tight text-white">
                        {detailPrice
                          ? `${detailPrice.amount}${detailPrice.period}`
                          : `Unavailable for ${cycle === "ANNUAL" ? "annual" : "monthly"} billing`}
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
              {error && (
                <div className="mb-3 rounded-xl border border-rose-500/20 bg-rose-500/10 px-3.5 py-2.5 text-xs leading-5 text-rose-300">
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
                <div className="grid gap-3.5 lg:grid-cols-3">
                  {availablePlans.map((plan) => {
                    const isPreviewingThis = previewingPlanCode === plan.code;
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
                    const price = priceLabel(plan, cycle);
                    const canChoose =
                      isOwner &&
                      includesFeature &&
                      !isCurrent &&
                      isUpgrade &&
                      Boolean(price);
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
                        className={`relative flex flex-col rounded-2xl border p-4 transition ${
                          isCurrent
                            ? "border-white/10 bg-[#12131a]"
                            : isPopular
                              ? "border-indigo-500/40 bg-[#161822]"
                              : "border-white/10 bg-[#161822] hover:border-white/20"
                        }`}
                      >
                        {/* Top status tag & price */}
                        <div className="flex items-start justify-between gap-2">
                          <div className="flex items-center gap-1.5">
                            <h3 className="text-sm font-bold text-white">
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
                          {includesFeature && !isCurrent && (
                            <span className="rounded-md border border-indigo-500/30 bg-indigo-500/10 px-2 py-0.5 text-[10px] font-medium text-indigo-200">
                              Unlocks
                            </span>
                          )}
                        </div>

                        <p className="mt-1 line-clamp-1 text-[11px] text-slate-400">
                          {tierConfig?.subtitle ?? plan.description}
                        </p>

                        {/* Price Block */}
                        <div className="mt-2.5 border-t border-white/8 pt-2.5">
                          {price ? (
                            <div>
                              <div className="flex flex-wrap items-baseline gap-1.5">
                                <span className="text-xl font-bold tracking-tight text-white">
                                  {price.amount}
                                </span>
                                <span className="text-[11px] text-slate-400">
                                  {price.period}
                                </span>
                                {price.baseAmount && (
                                  <span className="text-[11px] text-slate-500 line-through">
                                    {price.baseAmount}
                                  </span>
                                )}
                              </div>
                              {(price.discountPercent > 0 || price.taxPercent > 0) && (
                                <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[10px]">
                                  {price.discountPercent > 0 && (
                                    <span className="rounded border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.2 font-semibold text-emerald-300">
                                      -{price.discountPercent}%
                                    </span>
                                  )}
                                  {price.taxPercent > 0 && (
                                    <span className="text-slate-400">
                                      incl. {price.taxPercent}% VAT
                                    </span>
                                  )}
                                </div>
                              )}
                            </div>
                          ) : (
                            <div className="text-[11px] text-slate-400">
                              <p className="font-semibold text-slate-300">
                                Not available for{" "}
                                {cycle === "ANNUAL" ? "annual" : "monthly"}{" "}
                                billing
                              </p>
                              <p className="text-[10px] text-slate-500">
                                Switch billing cycle to view pricing.
                              </p>
                            </div>
                          )}
                        </div>

                        {/* Core Resource Metrics (Compact 2x2 grid) */}
                        <div className="mt-2.5 grid grid-cols-2 gap-x-3 gap-y-1.5 rounded-xl border border-white/5 bg-[#12131a] px-2.5 py-2 text-[11px]">
                          <div className="flex flex-col">
                            <span className="text-[10px] text-slate-500">Team inboxes</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_TEAM_INBOXES",
                                plan.quotas?.MAX_TEAM_INBOXES,
                              )}
                            </span>
                          </div>
                          <div className="flex flex-col">
                            <span className="text-[10px] text-slate-500">Teammates</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_AGENTS",
                                plan.quotas?.MAX_AGENTS,
                              )}
                            </span>
                          </div>
                          <div className="flex flex-col">
                            <span className="text-[10px] text-slate-500">Brands</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_BRANDS",
                                plan.quotas?.MAX_BRANDS,
                              )}
                            </span>
                          </div>
                          <div className="flex flex-col">
                            <span className="text-[10px] text-slate-500">Storage</span>
                            <span className="font-semibold text-slate-200">
                              {formatQuotaHuman(
                                "MAX_KB_SIZE_MB",
                                plan.quotas?.MAX_KB_SIZE_MB,
                              )}
                            </span>
                          </div>
                        </div>

                        {/* Feature List */}
                        <div className="mt-3 flex-1 space-y-1.5">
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
                                className={`flex items-start gap-2 text-xs leading-4 ${
                                  isTargetFeature
                                    ? "font-semibold text-white"
                                    : "text-slate-300"
                                }`}
                              >
                                <Check className="mt-0.5 h-3 w-3 shrink-0 text-white" />
                                <span>{item.label}</span>
                              </div>
                            );
                          })}
                        </div>

                        {/* Card Action Buttons */}
                        <div className="mt-4 flex items-center gap-2">
                          <button
                            type="button"
                            onClick={() => setDetailPlan(plan)}
                            className="inline-flex h-9 items-center justify-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3 text-xs font-medium text-slate-200 transition hover:bg-white/10 cursor-pointer"
                          >
                            <Eye className="h-3.5 w-3.5 text-white" />
                            Details
                          </button>
                          <button
                            type="button"
                            disabled={!canChoose || working}
                            onClick={() => void reviewPlan(plan)}
                            className={`inline-flex h-9 flex-1 items-center justify-center gap-1.5 rounded-xl px-3 text-xs font-semibold transition cursor-pointer disabled:cursor-not-allowed ${
                              isCurrent
                                ? "border border-white/10 bg-white/5 text-slate-400"
                                : !includesFeature
                                  ? "border border-white/5 bg-white/[0.02] text-slate-500"
                                  : isPopular
                                    ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/25"
                                    : "bg-white text-slate-900 hover:bg-slate-100"
                            }`}
                          >
                            {isPreviewingThis ? (
                              <Loader2 className="h-3.5 w-3.5 animate-spin" />
                            ) : isCurrent ? (
                              "Current plan"
                            ) : !includesFeature ? (
                              "Not in this tier"
                            ) : !isUpgrade ? (
                              "Lower tier"
                            ) : !price ? (
                              "Unavailable"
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
                <p className="mt-3 rounded-xl border border-amber-500/20 bg-amber-500/8 px-3.5 py-2.5 text-xs leading-5 text-amber-200">
                  Only a workspace owner can upgrade or change the subscription
                  plan. Please ask an owner to complete this upgrade.
                </p>
              )}
            </>
          )}
        </div>

        {/* Footer */}
        <footer className="flex flex-wrap items-center justify-between gap-3 border-t border-[#1f212e]/80 bg-[#0d0e12]/60 px-5 py-2.5">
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
