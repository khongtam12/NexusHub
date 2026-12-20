"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import Link from "next/link";
import {
  ArrowUpRight,
  Check,
  Clock3,
  Copy,
  CreditCard,
  Eye,
  Loader2,
  Mail,
  RefreshCw,
  ShieldCheck,
  X,
} from "lucide-react";
import { SettingsIcon } from "../ui/settings-icon";
import { toast } from "@/components/ui/toast";
import { buildSupportMailto, SUPPORT_EMAIL } from "@/constants/support";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { useSubscriptionEntitlements } from "@/hooks/use-subscription-entitlements";
import { getBillingErrorMessage, isPriceChangedError } from "@/lib/billing-error";
import {
  subscriptionService,
  type BillingCycle,
  type BillingOrder,
  type SubscriptionChangePreview,
  type SubscriptionOverview,
  type SubscriptionPlan,
  type ScheduledSubscriptionChange,
} from "@/services/subscription.service";
import { brandService } from "@/services/brand.service";
import { channelService } from "@/services/channel.service";
import { conversationService } from "@/services/conversation.service";
import { knowledgeStatsService } from "@/services/knowledge-stats.service";
import { membershipService } from "@/services/membership.service";
import {
  PLAN_FEATURE_LABELS,
  PLAN_FEATURE_MODULES,
  PLAN_TIER_CONFIGS,
  formatQuotaHuman,
} from "@/constants/plan-features";
import { BillingCheckoutReview } from "./billing-checkout-review";
import { BillingPaymentStatus } from "./billing-payment-status";
import { AiUsageOverviewCard } from "./ai-usage-overview-card";

const QUOTA_LABELS: Record<string, string> = {
  MAX_AGENTS: "Active teammates",
  MAX_CHANNELS: "Connected channels",
  MAX_TEAM_INBOXES: "Team inboxes",
  MAX_BRANDS: "Brands",
  MAX_KB_SIZE_MB: "Knowledge storage",
};

const QUOTA_MANAGE_LINKS: Record<string, { href: string; label: string }> = {
  MAX_TEAM_INBOXES: {
    href: "/dashboard/settings?tab=team-inbox",
    label: "Manage",
  },
  MAX_AGENTS: { href: "/dashboard/settings?tab=teammates", label: "Manage" },
  MAX_BRANDS: { href: "/dashboard/settings?tab=brands", label: "Manage" },
  MAX_CHANNELS: { href: "/dashboard/settings?tab=web-widget", label: "Manage" },
  MAX_KB_SIZE_MB: { href: "/dashboard/knowledge", label: "Manage" },
};

function formatUsedQuotaValue(key: string, value: number): string {
  if (key === "MAX_KB_SIZE_MB") {
    if (value <= 0) return "0 MB";
    if (value < 1) {
      const kb = Math.max(1, Math.round(value * 1024));
      return `${kb.toLocaleString()} KB`;
    }
    if (value >= 1024) {
      const gb = value / 1024;
      return `${Number(gb.toFixed(2))} GB`;
    }
    return `${Number(value.toFixed(2))} MB`;
  }
  return value.toLocaleString();
}

function readableDate(value: string | null): string {
  if (!value) return "Not set";
  return new Intl.DateTimeFormat(undefined, { dateStyle: "medium" }).format(
    new Date(value),
  );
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

function formatPrice(
  plan: SubscriptionPlan,
  cycle: BillingCycle,
): string | null {
  const price = plan.prices.find((item) => item.billingCycle === cycle);
  if (!price) return null;
  return formatMoneyMinor(price.totalMinor ?? price.amountMinor, price.currency);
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

export function SubscriptionSettings() {
  const [renderedAt] = useState(Date.now);
  const tenantId = useActiveWorkspace();
  const { can } = usePermissions();
  const [usageRefreshKey, setUsageRefreshKey] = useState(0);
  const {
    plans,
    overview,
    loading: subscriptionLoading,
    error: subscriptionError,
    refresh: refreshEntitlements,
  } = useSubscriptionEntitlements();
  const [selectedBillingCycle, setSelectedBillingCycle] =
    useState<BillingCycle | null>(null);
  const [preview, setPreview] = useState<SubscriptionChangePreview | null>(
    null,
  );
  const [selectedPlan, setSelectedPlan] = useState<SubscriptionPlan | null>(
    null,
  );
  const [detailPlan, setDetailPlan] = useState<SubscriptionPlan | null>(null);
  const [previewRenewEarly, setPreviewRenewEarly] = useState(false);
  const [applyImmediately, setApplyImmediately] = useState(true);
  const [switchingTiming, setSwitchingTiming] = useState(false);
  const [simulatingPayment, setSimulatingPayment] = useState(false);
  const [loading, setLoading] = useState(true);
  const [previewing, setPreviewing] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [usage, setUsage] = useState<Record<string, number>>({});
  const [scheduledChange, setScheduledChange] =
    useState<ScheduledSubscriptionChange | null>(null);
  const [orders, setOrders] = useState<BillingOrder[]>([]);
  const [updatingOrderId, setUpdatingOrderId] = useState<string | null>(null);
  const [activePaymentOrder, setActivePaymentOrder] =
    useState<BillingOrder | null>(null);
  const [checkingPayment, setCheckingPayment] = useState(false);
  const [checkoutIdempotencyKey, setCheckoutIdempotencyKey] = useState(() =>
    crypto.randomUUID(),
  );

  const load = useCallback(async () => {
    if (!tenantId) return;
    // Keep the effect itself free of synchronous state updates. Data loading starts
    // on the next microtask and every state change belongs to the async request.
    await Promise.resolve();
    setLoading(true);
    setError(null);
    try {
      const [
        summaryResult,
        channelsResult,
        inboxesResult,
        teammatesResult,
        kbStorageResult,
        ordersResult,
      ] = await Promise.allSettled([
        subscriptionService.getSummary(tenantId),
        channelService.getChannelsByTenant(tenantId),
        conversationService.getDetailedInboxesByTenant(tenantId),
        membershipService.getTeammates(tenantId),
        knowledgeStatsService.storageUsage(),
        subscriptionService.listOrders(tenantId),
      ]);

      if (ordersResult.status === "fulfilled") {
        setOrders(ordersResult.value);
      }

      let resolvedScheduled: ScheduledSubscriptionChange | null = null;
      let summaryUsage: Record<string, number> = {};

      if (summaryResult.status === "fulfilled" && summaryResult.value) {
        resolvedScheduled = summaryResult.value.scheduledChange ?? null;
        summaryUsage = summaryResult.value.usage ?? {};
      } else {
        const [fallbackScheduled, fallbackBrands] = await Promise.allSettled([
          subscriptionService.getScheduledChange(tenantId),
          brandService.listBrands(true),
        ]);
        if (fallbackScheduled.status === "fulfilled") {
          resolvedScheduled = fallbackScheduled.value ?? null;
        }
        if (fallbackBrands.status === "fulfilled") {
          summaryUsage.MAX_BRANDS = fallbackBrands.value.filter(
            (brand) => !brand.archived,
          ).length;
        }
      }

      setScheduledChange(resolvedScheduled);

      const activeTeammatesCount =
        teammatesResult.status === "fulfilled" &&
        Array.isArray(teammatesResult.value)
          ? teammatesResult.value.filter(
              (m) => !m.status || m.status === "ACTIVE",
            ).length
          : summaryUsage.MAX_AGENTS;

      const kbUsedMb =
        kbStorageResult.status === "fulfilled" &&
        kbStorageResult.value?.usedBytes != null
          ? kbStorageResult.value.usedBytes / (1024 * 1024)
          : 0;

      setUsage({
        ...summaryUsage,
        ...(activeTeammatesCount != null
          ? { MAX_AGENTS: activeTeammatesCount }
          : {}),
        ...(channelsResult.status === "fulfilled"
          ? { MAX_CHANNELS: channelsResult.value.length }
          : {}),
        ...(inboxesResult.status === "fulfilled"
          ? {
              MAX_TEAM_INBOXES: inboxesResult.value.filter(
                (inbox) => !Boolean(inbox.isArchived || inbox.archived),
              ).length,
            }
          : {}),
        MAX_KB_SIZE_MB: kbUsedMb,
      });
    } catch (loadError) {
      setError(
        getBillingErrorMessage(
          loadError,
          "Subscription details could not be loaded.",
        ),
      );
    } finally {
      setLoading(false);
    }
  }, [tenantId]);

  const refreshPaymentOrder = useCallback(async () => {
    if (!tenantId || !activePaymentOrder) return;
    setCheckingPayment(true);
    try {
      const nextOrder = await subscriptionService.getOrder(
        tenantId,
        activePaymentOrder.id,
      );
      setActivePaymentOrder(nextOrder);
      setOrders((current) => [
        nextOrder,
        ...current.filter((order) => order.id !== nextOrder.id),
      ]);
      if (nextOrder.status === "PAID" && nextOrder.fulfilledAt) {
        toast.success(`${nextOrder.targetPlanName} is now active.`);
        await Promise.all([load(), refreshEntitlements()]);
      }
    } catch (paymentError) {
      console.error("Could not refresh billing order", paymentError);
    } finally {
      setCheckingPayment(false);
    }
  }, [activePaymentOrder, load, refreshEntitlements, tenantId]);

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

  useEffect(() => {
    const timer = window.setTimeout(() => void load(), 0);
    return () => window.clearTimeout(timer);
  }, [load]);

  const billingCycle =
    selectedBillingCycle ?? overview?.billingCycle ?? "MONTHLY";

  const currentPlan = useMemo(
    () => plans.find((plan) => plan.code === overview?.planCode) ?? null,
    [overview?.planCode, plans],
  );
  const currentStatus = effectiveStatus(overview);

  function hasActivePriceForCycle(plan: SubscriptionPlan): boolean {
    return plan.prices.some((item) => item.billingCycle === billingCycle);
  }

  function canInspectPlan(plan: SubscriptionPlan): boolean {
    if (!overview) return false;
    const samePlan = plan.code === overview.planCode;
    const isResumeCanceled =
      samePlan && currentStatus === "ACTIVE" && overview.cancelAtPeriodEnd;
    if (!hasActivePriceForCycle(plan) && !isResumeCanceled) return false;
    if (!samePlan) {
      if (currentStatus === "PAST_DUE" || currentStatus === "SUSPENDED")
        return false;
      const isDowngrade = Boolean(
        currentPlan && plan.tierRank <= currentPlan.tierRank,
      );
      if (currentStatus === "ACTIVE" && scheduledChange && isDowngrade)
        return false;
      return true;
    }
    if (currentStatus !== "ACTIVE") return currentStatus !== "SUSPENDED";
    if (overview.cancelAtPeriodEnd) return true;
    if (scheduledChange) return false;
    return true;
  }

  function planActionLabel(plan: SubscriptionPlan): string {
    if (!overview) return "Review plan";
    const samePlan = plan.code === overview.planCode;
    if (samePlan && currentStatus === "ACTIVE" && overview.cancelAtPeriodEnd)
      return "Resume subscription";
    if (!hasActivePriceForCycle(plan))
      return billingCycle === "ANNUAL"
        ? "Annual billing unavailable"
        : "Monthly billing unavailable";
    if (samePlan && currentStatus === "TRIAL") return "Continue with paid plan";
    if (
      samePlan &&
      (currentStatus === "CANCELED" || currentStatus === "EXPIRED")
    )
      return "Reactivate plan";
    if (samePlan && currentStatus === "PAST_DUE") return "Fix payment";
    if (samePlan && currentStatus === "ACTIVE" && overview.cancelAtPeriodEnd)
      return "Resume subscription";
    if (samePlan && currentStatus === "ACTIVE" && scheduledChange)
      return "Next period already paid";
    if (
      samePlan &&
      currentStatus === "ACTIVE" &&
      overview.billingCycle !== billingCycle
    ) {
      return "Review billing change";
    }
    if (samePlan && currentStatus === "ACTIVE") return "Renew early";
    if (samePlan) return "Current plan";
    if (currentStatus === "PAST_DUE") return "Resolve payment first";
    if (currentStatus === "SUSPENDED") return "Contact support";
    if (currentPlan && plan.tierRank > currentPlan.tierRank)
      return "Review upgrade";
    if (currentStatus === "ACTIVE" && scheduledChange)
      return "Next period already paid";
    return "Review downgrade";
  }

  async function inspectChange(plan: SubscriptionPlan) {
    if (!tenantId || !canInspectPlan(plan)) return;
    const renewEarly = Boolean(
      overview &&
      currentStatus === "ACTIVE" &&
      !overview.cancelAtPeriodEnd &&
      plan.code === overview.planCode &&
      overview.billingCycle === billingCycle,
    );
    setPreviewing(plan.code);
    setError(null);
    try {
      const change = await subscriptionService.previewChange(
        tenantId,
        plan.code,
        billingCycle,
        renewEarly,
        true,
      );
      setSelectedPlan(plan);
      setPreviewRenewEarly(renewEarly);
      setApplyImmediately(true);
      setCheckoutIdempotencyKey(crypto.randomUUID());
      setPreview(change);
    } catch (previewError) {
      const msg = getBillingErrorMessage(
        previewError,
        "This plan change could not be reviewed.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setPreviewing(null);
    }
  }

  async function switchUpgradeTiming(nextApplyImmediately: boolean) {
    if (
      !tenantId ||
      !selectedPlan ||
      !preview ||
      nextApplyImmediately === applyImmediately
    )
      return;
    setSwitchingTiming(true);
    setError(null);
    try {
      const change = await subscriptionService.previewChange(
        tenantId,
        selectedPlan.code,
        preview.billingCycle,
        previewRenewEarly,
        nextApplyImmediately,
      );
      setApplyImmediately(nextApplyImmediately);
      setCheckoutIdempotencyKey(crypto.randomUUID());
      setPreview(change);
    } catch (previewError) {
      const msg = getBillingErrorMessage(
        previewError,
        "The billing timing could not be changed.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setSwitchingTiming(false);
    }
  }

  async function startCheckout() {
    if (!tenantId || !selectedPlan || !preview) return;
    setSimulatingPayment(true);
    setError(null);
    try {
      if (!preview.checkoutRequired) {
        await subscriptionService.simulateCheckout(
          tenantId,
          selectedPlan.code,
          preview.billingCycle,
          previewRenewEarly,
          applyImmediately,
        );
        setPreview(null);
        toast.success(`${selectedPlan.name} was updated successfully.`);
        await Promise.all([load(), refreshEntitlements()]);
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
        previewRenewEarly,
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
      toast.success(
        preview.effectiveImmediately
          ? `Payment confirmed. ${selectedPlan.name} is now active.`
          : `Payment confirmed. ${selectedPlan.name} is scheduled for the next period.`,
      );
      await Promise.all([load(), refreshEntitlements()]);
    } catch (checkoutError) {
      if (isPriceChangedError(checkoutError) && tenantId && selectedPlan && preview) {
        const msg = getBillingErrorMessage(
          checkoutError,
          "Plan pricing was just updated. Please review the updated total before paying.",
        );
        toast.error(msg);
        try {
          const refreshedPreview = await subscriptionService.previewChange(
            tenantId,
            selectedPlan.code,
            preview.billingCycle,
            previewRenewEarly,
            applyImmediately,
          );
          setPreview(refreshedPreview);
          setCheckoutIdempotencyKey(crypto.randomUUID());
        } catch {
          // Keep error state visible if refresh fails
        }
        return;
      }
      const msg = getBillingErrorMessage(
        checkoutError,
        "The payment order could not be created. Try again.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setSimulatingPayment(false);
    }
  }

  async function cancelOrder(orderId: string) {
    if (!tenantId || updatingOrderId) return;
    setUpdatingOrderId(orderId);
    setError(null);
    try {
      await subscriptionService.cancelOrder(tenantId, orderId);
      if (activePaymentOrder?.id === orderId) {
        setActivePaymentOrder(null);
      }
      toast.success("The unpaid order was canceled.");
      await load();
    } catch (cancelError) {
      const msg = getBillingErrorMessage(
        cancelError,
        "The unpaid order could not be canceled.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setUpdatingOrderId(null);
    }
  }

  function resumePayment(order: BillingOrder) {
    setActivePaymentOrder(order);
  }

  async function retryOrder(orderId: string) {
    if (!tenantId || updatingOrderId) return;
    setUpdatingOrderId(orderId);
    setError(null);
    try {
      const order = await subscriptionService.retryOrder(tenantId, orderId);
      if (
        order.latestPayment?.qrUrl ||
        (order.latestPayment?.checkoutUrl &&
          /^https?:\/\//i.test(order.latestPayment.checkoutUrl))
      ) {
        setActivePaymentOrder(order);
        return;
      }
      toast.success("A new payment attempt is ready.");
      await load();
    } catch (retryError) {
      const msg = getBillingErrorMessage(
        retryError,
        "A new payment attempt could not be created.",
      );
      setError(msg);
      toast.error(msg);
    } finally {
      setUpdatingOrderId(null);
    }
  }

  if (loading || subscriptionLoading) {
    return (
      <div className="flex h-full flex-col overflow-hidden bg-[#090a0d]">
        <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
          <div className="flex items-center gap-3">
            <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
              <SettingsIcon
                name="subscription"
                className="h-4.5 w-4.5 text-white"
              />
            </span>
            <div>
              <h1 className="text-lg font-bold text-white tracking-tight">
                Plans &amp; billing
              </h1>
              <p className="text-xs text-slate-400 hidden sm:block">
                Manage your workspace subscription, feature access, and resource
                limits.
              </p>
            </div>
          </div>
        </div>
        <div className="flex flex-1 items-center justify-center text-xs text-slate-400">
          <Loader2 className="mr-2 h-4 w-4 animate-spin text-white" /> Loading
          subscription...
        </div>
      </div>
    );
  }

  return (
    <div className="flex h-full flex-col overflow-hidden bg-[#090a0d] text-white">
      {/* Top Header Bar */}
      <div className="flex h-[68px] items-center justify-between border-b border-[#1f212e]/60 bg-[#0d0e12]/40 px-8 shrink-0 backdrop-blur-md">
        <div className="flex items-center gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-gradient-to-b from-white/10 to-white/5 text-white shadow-[inset_0_1px_1px_rgba(255,255,255,0.15)]">
            <SettingsIcon
              name="subscription"
              className="h-4.5 w-4.5 text-white"
            />
          </span>
          <div>
            <h1 className="text-lg font-bold text-white tracking-tight">
              Plans &amp; billing
            </h1>
            <p className="text-xs text-slate-400 hidden sm:block">
              Your plan controls workspace capabilities and resource
              limits—teammate roles still control permissions.
            </p>
          </div>
        </div>

        <button
          type="button"
          onClick={() => {
            void load();
            setUsageRefreshKey((value) => value + 1);
          }}
          className="flex items-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 py-2 text-xs font-semibold text-slate-200 hover:bg-white/10 hover:text-white transition cursor-pointer"
        >
          <RefreshCw className="h-3.5 w-3.5" /> Refresh
        </button>
      </div>

      {/* Main Content Area */}
      <div className="flex-1 overflow-y-auto px-8 py-6 space-y-6">
        {(error || subscriptionError) && (
          <div className="rounded-xl border border-rose-500/30 bg-rose-500/10 px-4 py-3 text-xs text-rose-200">
            {error || subscriptionError}
          </div>
        )}

        {scheduledChange && (
          <section className="rounded-2xl border border-amber-500/30 bg-amber-500/[0.06] px-5 py-4">
            <p className="text-sm font-semibold text-amber-200">
              {scheduledChange.targetPlanCode} (
              {scheduledChange.targetBillingCycle.toLowerCase()}) is paid and
              scheduled for {readableDate(scheduledChange.effectiveAt)}
            </p>
            <p className="mt-1 text-xs leading-5 text-amber-200/70">
              Your current plan remains active until then. Paid next-period
              plans cannot be canceled or changed.
            </p>
          </section>
        )}

        {overview && (
          <>
            {currentStatus === "SUSPENDED" && (
              <section className="rounded-2xl border border-red-500/35 bg-red-500/10 px-5 py-4 text-xs text-red-100">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0 flex-1">
                    <p className="font-semibold text-red-200">
                      Subscription suspended — contact support
                    </p>
                    <p className="mt-1 leading-5 text-red-100/85">
                      This workspace&apos;s subscription is currently suspended. Self-service plan changes and workspace operations are locked until support restores the account.
                    </p>
                    {overview.tenantId && (
                      <div className="mt-2.5 inline-flex items-center gap-2 rounded-lg border border-red-400/25 bg-black/25 px-2.5 py-1">
                        <span className="text-[10px] uppercase tracking-wider text-red-200/70">
                          Workspace ID
                        </span>
                        <code className="font-mono text-[11px] text-red-100">
                          {overview.tenantId}
                        </code>
                        <button
                          type="button"
                          onClick={() => {
                            if (typeof navigator !== "undefined" && navigator.clipboard) {
                              void navigator.clipboard.writeText(overview.tenantId);
                              toast.success("Workspace ID copied");
                            }
                          }}
                          className="inline-flex cursor-pointer items-center gap-1 rounded bg-white/10 px-1.5 py-0.5 text-[10px] font-medium text-white transition hover:bg-white/20"
                        >
                          <Copy className="h-3 w-3" />
                          Copy
                        </button>
                      </div>
                    )}
                  </div>
                  <a
                    href={buildSupportMailto({
                      subject: `Suspended Workspace Support (${overview.tenantId})`,
                      tenantId: overview.tenantId,
                      planName: overview.planName,
                      status: "SUSPENDED",
                    })}
                    className="inline-flex h-8 shrink-0 items-center gap-1.5 rounded-lg border border-red-400/40 bg-red-500/20 px-3 text-[11px] font-semibold text-red-100 transition hover:bg-red-500/30"
                  >
                    <Mail className="h-3.5 w-3.5" />
                    Contact support
                  </a>
                </div>
              </section>
            )}
            {currentStatus === "EXPIRED" && (
              <section className="rounded-2xl border border-rose-500/35 bg-rose-500/10 px-5 py-4 text-xs text-rose-100">
                <p className="font-semibold text-rose-200">
                  Subscription expired — operations paused
                </p>
                <p className="mt-1 leading-5 text-rose-100/85">
                  Your billing period has ended. You can renew your current plan or select a lower plan below (after freeing any resources above the new plan&apos;s limits).
                </p>
              </section>
            )}
          <section className="grid overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] shadow-sm lg:grid-cols-[1.4fr_1fr]">
            <div className="flex flex-col justify-center p-6">
              <div className="flex flex-wrap items-center gap-2">
                <span
                  className={`rounded-full border px-2.5 py-0.5 text-[11px] font-semibold ${
                    currentStatus === "EXPIRED" || currentStatus === "SUSPENDED"
                      ? "border-red-500/35 bg-red-500/15 text-red-300"
                      : currentStatus === "PAST_DUE" || currentStatus === "CANCELED"
                        ? "border-amber-500/35 bg-amber-500/15 text-amber-300"
                        : "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                  }`}
                >
                  {currentStatus}
                </span>
              </div>
              <div className="mt-4 flex items-start gap-3.5">
                <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white">
                  <SettingsIcon
                    name="subscription"
                    className="h-5 w-5 text-white"
                  />
                </span>
                <div>
                  <p className="text-xs text-slate-400">Current plan</p>
                  <h2 className="mt-0.5 text-2xl font-bold tracking-tight text-white">
                    {overview.planName}
                  </h2>
                  <p className="mt-1 text-xs leading-5 text-slate-400">
                    {PLAN_TIER_CONFIGS[overview.planCode]?.subtitle ??
                      currentPlan?.description}
                  </p>
                </div>
              </div>
            </div>

            {overview.billingCycle && overview.currentPeriodEnd ? (
              <div className="grid border-t border-[#1f212e]/80 bg-[#161822]/60 sm:grid-cols-2 lg:grid-cols-1 lg:border-l lg:border-t-0">
                <div className="p-5 flex flex-col justify-center">
                  <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                    <CreditCard className="h-3.5 w-3.5 text-white" />
                    Billing cycle
                  </div>
                  <p className="mt-1.5 text-sm font-semibold text-white">
                    {overview.billingCycle === "ANNUAL" ? "Annual" : "Monthly"}
                    {currentPlan &&
                    formatPrice(currentPlan, overview.billingCycle)
                      ? ` · ${formatPrice(currentPlan, overview.billingCycle)}/${overview.billingCycle === "ANNUAL" ? "year" : "month"}`
                      : ""}
                  </p>
                </div>
                <div className="border-t border-[#1f212e]/80 p-5 flex flex-col justify-center sm:border-l sm:border-t-0 lg:border-l-0 lg:border-t">
                  <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                    <Clock3 className="h-3.5 w-3.5 text-white" />
                    {overview.cancelAtPeriodEnd ? "Ends on" : "Next renewal"}
                  </div>
                  <p className="mt-1.5 text-sm font-semibold text-white">
                    {overview.cancelAtPeriodEnd
                      ? `Ends on ${readableDate(overview.currentPeriodEnd)}`
                      : readableDate(overview.currentPeriodEnd)}
                  </p>
                </div>
              </div>
            ) : (
              <div className="grid border-t border-[#1f212e]/80 bg-[#161822]/60 sm:grid-cols-2 lg:grid-cols-1 lg:border-l lg:border-t-0">
                <div className="p-5 flex flex-col justify-center">
                  <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                    <CreditCard className="h-3.5 w-3.5 text-white" />
                    Billing status
                  </div>
                  <p className="mt-1.5 text-sm font-semibold text-white">
                    {currentStatus === "TRIAL" && overview.trialEndsAt
                      ? (() => {
                          const daysLeft = Math.max(
                            0,
                            Math.ceil(
                              (new Date(overview.trialEndsAt).getTime() -
                                renderedAt) /
                                86_400_000,
                            ),
                          );
                          return `Free trial (${daysLeft} ${daysLeft === 1 ? "day" : "days"} left)`;
                        })()
                      : "Standard workspace plan"}
                  </p>
                </div>
                <div className="border-t border-[#1f212e]/80 p-5 flex flex-col justify-center sm:border-l sm:border-t-0 lg:border-l-0 lg:border-t">
                  <div className="flex items-center gap-2 text-xs font-medium text-slate-400">
                    <ShieldCheck className="h-3.5 w-3.5 text-white" />
                    Plan access
                  </div>
                  <div className="mt-1.5 flex flex-wrap items-center justify-between gap-2">
                    <p className="text-sm font-semibold text-white">
                      Full access to {overview.planName} features
                    </p>
                    {currentPlan && (
                      <button
                        type="button"
                        onClick={() => setDetailPlan(currentPlan)}
                        className="inline-flex items-center gap-1.5 rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 text-xs font-medium text-slate-200 hover:bg-white/10 hover:text-white transition cursor-pointer"
                      >
                        <Eye className="h-3.5 w-3.5 text-white" />
                        View plan details
                      </button>
                    )}
                  </div>
                </div>
              </div>
            )}
          </section>
          </>
        )}

        {tenantId && can("settings:billing") && (
          <AiUsageOverviewCard
            key={`${tenantId}-summary`}
            tenantId={tenantId}
            refreshKey={usageRefreshKey}
            section="summary"
            onCreditsPurchased={() => {
              setUsageRefreshKey((k) => k + 1);
              void refreshEntitlements();
            }}
          />
        )}

        <section id="available-subscription-plans" className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-5 shadow-sm">
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div>
              <h2 className="text-sm font-bold text-white tracking-tight">
                Available plans
              </h2>
              <p className="mt-0.5 text-xs text-slate-400">
                One workspace can have one active plan at a time.
              </p>
            </div>
            <div className="inline-flex w-fit items-center rounded-lg border border-white/10 bg-[#0d0e12] p-1 text-xs">
              <button
                type="button"
                onClick={() => setSelectedBillingCycle("MONTHLY")}
                className={`rounded-md px-3 py-1.5 font-medium transition cursor-pointer ${
                  billingCycle === "MONTHLY"
                    ? "bg-indigo-600 text-white shadow-sm"
                    : "text-slate-400 hover:text-white"
                }`}
              >
                Monthly
              </button>
              <button
                type="button"
                onClick={() => setSelectedBillingCycle("ANNUAL")}
                className={`flex items-center gap-1.5 rounded-md px-3 py-1.5 font-medium transition cursor-pointer ${
                  billingCycle === "ANNUAL"
                    ? "bg-indigo-600 text-white shadow-sm"
                    : "text-slate-400 hover:text-white"
                }`}
              >
                <span>Annual</span>
                {computeAnnualSavePercent(plans) > 0 && (
                  <span className="rounded bg-white/10 px-1 py-0.2 text-[10px] font-semibold text-white">
                    -{computeAnnualSavePercent(plans)}%
                  </span>
                )}
              </button>
            </div>
          </div>

          <div className="grid gap-4 lg:grid-cols-3">
            {plans.map((plan) => {
              const isCurrent = plan.code === overview?.planCode;
              const isScheduledNext =
                scheduledChange?.targetPlanCode === plan.code;
              const selectable = canInspectPlan(plan);
              const priceObj = plan.prices.find(
                (item) => item.billingCycle === billingCycle,
              );
              const price = formatPrice(plan, billingCycle);
              const hasDiscount = (priceObj?.discountMinor ?? 0) > 0;
              const hasTax = (priceObj?.taxPercent ?? 0) > 0;
              const tierConfig = PLAN_TIER_CONFIGS[plan.code];
              const isPopular = tierConfig?.isPopular && !isCurrent;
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
                  className={`flex min-h-[400px] flex-col rounded-2xl border p-5 transition ${
                    isCurrent
                      ? "border-white/10 bg-[#12131a]"
                      : isPopular
                        ? "border-indigo-500/40 bg-[#161822]"
                        : isScheduledNext
                          ? "border-amber-500/40 bg-[#161822]/90"
                          : "border-white/10 bg-[#161822] hover:border-white/20"
                  }`}
                >
                  <div className="flex items-start justify-between gap-3">
                    <div>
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
                        {isScheduledNext && (
                          <span className="rounded-full border border-amber-500/30 bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-300">
                            Scheduled
                          </span>
                        )}
                      </div>
                      <p className="mt-1 text-xs leading-5 text-slate-400">
                        {tierConfig?.subtitle ?? plan.description}
                      </p>
                    </div>
                  </div>

                  <div className="mt-4 border-b border-white/8 pb-3">
                    {price && priceObj ? (
                      <div>
                        <div className="flex flex-wrap items-baseline gap-x-2 gap-y-0.5">
                          <p className="text-2xl font-bold tracking-tight text-white">
                            {price}
                            <span className="ml-1 text-xs font-normal text-slate-400">
                              /{billingCycle === "MONTHLY" ? "month" : "year"}
                            </span>
                          </p>
                          {hasDiscount && (
                            <span className="text-xs text-slate-500 line-through">
                              {formatMoneyMinor(priceObj.amountMinor, priceObj.currency)}
                            </span>
                          )}
                        </div>
                        {(hasDiscount || hasTax) && (
                          <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[10px]">
                            {hasDiscount && (priceObj.discountPercent ?? 0) > 0 && (
                              <span className="rounded border border-emerald-500/30 bg-emerald-500/10 px-1.5 py-0.5 font-semibold text-emerald-300">
                                -{priceObj.discountPercent}%
                              </span>
                            )}
                            {hasTax && (
                              <span className="text-slate-400">
                                incl. {priceObj.taxPercent}% VAT
                              </span>
                            )}
                          </div>
                        )}
                      </div>
                    ) : (
                      <div>
                        <p className="text-xs font-semibold text-slate-300">
                          Not available for{" "}
                          {billingCycle === "ANNUAL" ? "annual" : "monthly"}{" "}
                          billing
                        </p>
                        <p className="mt-0.5 text-[11px] text-slate-500">
                          Switch billing cycle to view available pricing.
                        </p>
                      </div>
                    )}
                  </div>

                  {/* Core Quotas Box */}
                  <div className="mt-3 rounded-xl border border-white/5 bg-[#12131a] p-2.5 space-y-1.5 text-[11px]">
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

                  {/* Curated Tier Features */}
                  <div className="mt-4 flex-1 space-y-2">
                    {tierConfig?.inheritedFrom && (
                      <p className="text-[11px] font-medium text-slate-400">
                        Everything in {tierConfig.inheritedFrom}, plus:
                      </p>
                    )}
                    {curated.map((item) => (
                      <div
                        key={item.key}
                        className="flex items-start gap-2 text-xs text-slate-300"
                      >
                        <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-white" />
                        <span>{item.label}</span>
                      </div>
                    ))}
                  </div>

                  {/* Actions */}
                  <div className="mt-5 flex items-center gap-2">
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
                      disabled={!selectable || previewing === plan.code}
                      onClick={() => void inspectChange(plan)}
                      className={`inline-flex h-9 flex-1 items-center justify-center gap-2 rounded-xl px-4 text-xs font-semibold transition cursor-pointer disabled:cursor-not-allowed ${
                        selectable
                          ? isPopular
                            ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/25"
                            : "bg-white text-slate-900 hover:bg-slate-100"
                          : "border border-white/10 bg-white/5 text-slate-500"
                      }`}
                    >
                      {previewing === plan.code && (
                        <Loader2 className="h-3.5 w-3.5 animate-spin text-white" />
                      )}
                      {planActionLabel(plan)}
                    </button>
                  </div>
                </article>
              );
            })}
          </div>
        </section>

        {currentPlan && (
          <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 space-y-4 shadow-sm">
            <div>
              <h2 className="text-sm font-bold text-white tracking-tight">
                Current plan limits
              </h2>
              <p className="mt-0.5 text-xs text-slate-400">
                Real-time workspace resource usage against your{" "}
                {currentPlan.name} plan allowances.
              </p>
            </div>
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {Object.entries(currentPlan.quotas).map(([key, quota]) => {
                const isUnlimited = quota.unlimited;
                const limit = quota.limit;
                const currentUsage = usage[key];
                const humanFormatted = formatQuotaHuman(key, quota);
                const hasMeter =
                  currentUsage != null && !isUnlimited && limit != null;
                const isOverLimit = hasMeter && currentUsage > limit;
                const isAtLimit =
                  hasMeter && !isOverLimit && currentUsage >= limit;
                const manageLink = QUOTA_MANAGE_LINKS[key];

                const footerStatusText = (() => {
                  if (isUnlimited) return "Unlimited workspace allowance";
                  if (!hasMeter || limit == null)
                    return "Included in your current plan";
                  if (isOverLimit) {
                    const excess = currentUsage - limit;
                    return key === "MAX_KB_SIZE_MB"
                      ? `Exceeds limit by ${formatUsedQuotaValue("MAX_KB_SIZE_MB", excess)}`
                      : `Exceeds limit by ${excess.toLocaleString()}`;
                  }
                  if (isAtLimit) {
                    return "100% of plan allowance in use";
                  }
                  const remaining = Math.max(0, limit - currentUsage);
                  return key === "MAX_KB_SIZE_MB"
                    ? `${formatUsedQuotaValue("MAX_KB_SIZE_MB", remaining)} available`
                    : `${remaining.toLocaleString()} available`;
                })();

                return (
                  <div
                    key={key}
                    className={`flex flex-col justify-between rounded-xl border bg-[#161822] p-4 transition ${
                      isOverLimit ? "border-amber-500/30" : "border-white/10"
                    }`}
                  >
                    <div>
                      <div className="flex items-center justify-between gap-2">
                        <p className="text-xs text-slate-400">
                          {QUOTA_LABELS[key] ?? key}
                        </p>
                        {isOverLimit ? (
                          <span className="rounded border border-amber-500/30 bg-amber-500/10 px-1.5 py-0.5 text-[10px] font-medium text-amber-300">
                            Over limit
                          </span>
                        ) : isAtLimit ? (
                          <span className="rounded border border-white/15 bg-white/10 px-1.5 py-0.5 text-[10px] font-medium text-slate-300">
                            Full
                          </span>
                        ) : null}
                      </div>
                      <p className="mt-1.5 text-base font-bold text-white">
                        {hasMeter
                          ? `${formatUsedQuotaValue(key, currentUsage)} / ${humanFormatted}`
                          : humanFormatted}
                      </p>
                    </div>

                    <div className="mt-3.5 space-y-2">
                      {hasMeter ? (
                        <div className="h-1.5 overflow-hidden rounded-full bg-white/10">
                          <div
                            className={`h-full rounded-full transition-all ${
                              isOverLimit ? "bg-amber-400" : "bg-white"
                            }`}
                            style={{
                              width: `${Math.min(100, (currentUsage / Math.max(0.0001, limit)) * 100)}%`,
                            }}
                          />
                        </div>
                      ) : (
                        <div className="h-1.5 overflow-hidden rounded-full bg-white/5" />
                      )}

                      <div className="flex items-center justify-between gap-2 text-[11px]">
                        <span
                          className={
                            isOverLimit ? "text-amber-300/90" : "text-slate-400"
                          }
                        >
                          {footerStatusText}
                        </span>
                        {manageLink && (
                          <Link
                            href={manageLink.href}
                            className="inline-flex items-center gap-1 font-medium text-slate-300 transition hover:text-white"
                          >
                            <span>{manageLink.label}</span>
                            <ArrowUpRight className="h-3 w-3 text-white" />
                          </Link>
                        )}
                      </div>
                    </div>
                  </div>
                );
              })}
            </div>
          </section>
        )}

        {tenantId && can("settings:billing") && (
          <AiUsageOverviewCard
            key={`${tenantId}-details`}
            tenantId={tenantId}
            refreshKey={usageRefreshKey}
            section="details"
          />
        )}

        {orders.length > 0 && (
          <section className="rounded-2xl border border-[#1f212e]/80 bg-[#12131a] p-6 shadow-sm">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h2 className="text-sm font-bold text-white tracking-tight">
                  Recent orders
                </h2>
                <p className="mt-0.5 text-xs text-slate-400">
                  Payment and plan-fulfillment history for this workspace.
                </p>
              </div>
              <span className="rounded-full border border-white/10 bg-white/5 px-2.5 py-0.5 text-[11px] font-medium text-slate-400">
                Latest {Math.min(orders.length, 5)} of {orders.length}
              </span>
            </div>

            <div className="mt-4 overflow-x-auto rounded-xl border border-white/10 bg-[#0e1017]">
              <table className="w-full border-collapse text-left text-xs">
                <thead>
                  <tr className="border-b border-white/8 bg-white/[0.02] text-[11px] font-semibold uppercase tracking-wider text-slate-400">
                    <th className="px-4 py-2.5">Plan &amp; Order</th>
                    <th className="px-4 py-2.5">Cycle</th>
                    <th className="px-4 py-2.5 text-right">Amount</th>
                    <th className="px-4 py-2.5">Status</th>
                    <th className="px-4 py-2.5 text-right">Action</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-white/5">
                  {orders.slice(0, 5).map((order) => {
                    const statusStyle =
                      order.status === "PAID" && order.fulfilledAt
                        ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                        : order.status === "PAID"
                          ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
                          : order.status === "PENDING_PAYMENT"
                            ? "border-sky-500/30 bg-sky-500/10 text-sky-300"
                            : order.status === "PAYMENT_FAILED"
                              ? "border-rose-500/30 bg-rose-500/10 text-rose-300"
                              : "border-white/10 bg-white/5 text-slate-400";

                    const hasAction =
                      order.status === "PENDING_PAYMENT" ||
                      order.status === "PAYMENT_FAILED" ||
                      order.status === "EXPIRED";

                    return (
                      <tr
                        key={order.id}
                        className="transition hover:bg-white/[0.025]"
                      >
                        <td className="px-4 py-3">
                          <div className="font-semibold text-white">
                            {order.targetPlanName}
                          </div>
                          <div className="mt-0.5 font-mono text-[11px] text-slate-500">
                            {order.orderNumber} ·{" "}
                            {readableDate(order.createdAt)}
                          </div>
                        </td>
                        <td className="px-4 py-3 text-slate-300">
                          {order.billingCycle === "ANNUAL"
                            ? "Annual"
                            : "Monthly"}
                        </td>
                        <td className="px-4 py-3 text-right font-semibold tabular-nums text-white">
                          {new Intl.NumberFormat("vi-VN", {
                            style: "currency",
                            currency: order.currency,
                            maximumFractionDigits: 0,
                          }).format(order.totalMinor)}
                        </td>
                        <td className="px-4 py-3">
                          <span
                            className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-[10px] font-semibold tracking-wide ${statusStyle}`}
                          >
                            {order.status === "PAID" && !order.fulfilledAt
                              ? "PAID · NEEDS REVIEW"
                              : order.status.replaceAll("_", " ")}
                          </span>
                        </td>
                        <td className="px-4 py-3 text-right">
                          {hasAction ? (
                            <div className="inline-flex items-center justify-end gap-1.5">
                              {order.status === "PENDING_PAYMENT" && (
                                <button
                                  type="button"
                                  onClick={() => resumePayment(order)}
                                  className="cursor-pointer rounded-lg bg-orange-600 px-2.5 py-1 text-[11px] font-semibold text-white transition hover:bg-orange-500"
                                >
                                  Pay now
                                </button>
                              )}
                              {(order.status === "PENDING_PAYMENT" ||
                                order.status === "PAYMENT_FAILED") && (
                                <button
                                  type="button"
                                  disabled={updatingOrderId === order.id}
                                  onClick={() => void cancelOrder(order.id)}
                                  className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-50"
                                >
                                  Cancel
                                </button>
                              )}
                              {(order.status === "EXPIRED" ||
                                order.status === "PAYMENT_FAILED") && (
                                <button
                                  type="button"
                                  disabled={updatingOrderId === order.id}
                                  onClick={() => void retryOrder(order.id)}
                                  className="cursor-pointer rounded-lg border border-white/10 bg-white/5 px-2.5 py-1 text-[11px] font-medium text-white transition hover:bg-white/10 disabled:opacity-50"
                                >
                                  Retry
                                </button>
                              )}
                            </div>
                          ) : (
                            <span className="text-slate-600">—</span>
                          )}
                        </td>
                      </tr>
                    );
                  })}
                </tbody>
              </table>
            </div>
          </section>
        )}

        <div className="flex flex-wrap items-center justify-between gap-2 rounded-xl border border-white/[0.06] bg-white/[0.02] px-4 py-3 text-xs text-slate-400">
          <span>Need help with billing, invoices, or workspace access?</span>
          <a
            href={buildSupportMailto({
              subject: overview?.tenantId
                ? `Billing Support (${overview.tenantId})`
                : "Billing Support",
              tenantId: overview?.tenantId ?? tenantId ?? null,
              planName: overview?.planName ?? null,
              status: currentStatus ?? null,
            })}
            className="inline-flex items-center gap-1.5 font-medium text-slate-200 transition hover:text-white hover:underline"
          >
            <Mail className="h-3.5 w-3.5" />
            {SUPPORT_EMAIL}
          </a>
        </div>
      </div>

      {preview && selectedPlan && (
        <BillingCheckoutReview
          currentPlan={currentPlan}
          currentBillingCycle={overview?.billingCycle ?? null}
          currentStatus={currentStatus}
          currentPeriodEnd={overview?.currentPeriodEnd ?? null}
          plan={selectedPlan}
          preview={preview}
          applyImmediately={applyImmediately}
          switchingTiming={switchingTiming}
          submitting={simulatingPayment}
          scheduledChange={scheduledChange}
          onBack={() => setPreview(null)}
          onChangeTiming={(next) => void switchUpgradeTiming(next)}
          onContinue={() => void startCheckout()}
        />
      )}

      {activePaymentOrder && (
        <BillingPaymentStatus
          order={activePaymentOrder}
          refreshing={checkingPayment}
          canceling={updatingOrderId === activePaymentOrder.id}
          onCheckAgain={() => void refreshPaymentOrder()}
          onCancelOrder={() => void cancelOrder(activePaymentOrder.id)}
          onClose={() => setActivePaymentOrder(null)}
        />
      )}

      {detailPlan && (
        <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/80 p-4 backdrop-blur-md">
          <div
            role="dialog"
            aria-modal="true"
            aria-labelledby="plan-detail-title"
            className="flex max-h-[88vh] w-full max-w-2xl flex-col overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] shadow-[0_24px_64px_rgba(0,0,0,0.7)]"
          >
            {/* Modal Header */}
            <header className="flex items-start justify-between border-b border-[#1f212e]/80 px-6 py-4">
              <div>
                <div className="flex items-center gap-2">
                  <h3
                    id="plan-detail-title"
                    className="text-base font-bold text-white"
                  >
                    {detailPlan.name} Plan
                  </h3>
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
                <p className="mt-1 text-xs text-slate-400">
                  {PLAN_TIER_CONFIGS[detailPlan.code]?.subtitle ??
                    detailPlan.description}
                </p>
              </div>
              <button
                type="button"
                onClick={() => setDetailPlan(null)}
                className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/5 hover:text-white cursor-pointer"
                aria-label="Close"
              >
                <X className="h-4 w-4 text-white" />
              </button>
            </header>

            {/* Modal Body */}
            <div className="overflow-y-auto px-6 py-5 space-y-5">
              {/* Price & Action Strip */}
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-white/10 bg-[#161822] p-4">
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-xs text-slate-400">
                      {billingCycle === "ANNUAL"
                        ? "Annual billing"
                        : "Monthly billing"}
                    </span>
                    {billingCycle === "ANNUAL" && (
                      <span className="rounded bg-white/10 px-1.5 py-0.2 text-[10px] font-semibold text-white">
                        Save 20%
                      </span>
                    )}
                  </div>
                  <p className="mt-0.5 text-xl font-bold tracking-tight text-white">
                    {formatPrice(detailPlan, billingCycle) ??
                      "Unavailable for this cycle"}
                  </p>
                </div>
                <button
                  type="button"
                  disabled={
                    !canInspectPlan(detailPlan) ||
                    previewing === detailPlan.code
                  }
                  onClick={() => {
                    const target = detailPlan;
                    setDetailPlan(null);
                    void inspectChange(target);
                  }}
                  className={`inline-flex h-9 items-center justify-center gap-2 rounded-xl px-4 text-xs font-semibold transition cursor-pointer disabled:cursor-not-allowed ${
                    canInspectPlan(detailPlan)
                      ? "bg-indigo-600 text-white hover:bg-indigo-500 shadow-md shadow-indigo-600/20"
                      : "border border-white/10 bg-white/5 text-slate-500"
                  }`}
                >
                  {planActionLabel(detailPlan)}
                </button>
              </div>

              {/* Core Resource Quotas */}
              <div>
                <h4 className="text-xs font-semibold text-slate-300">
                  Resource limits
                </h4>
                <div className="mt-2 grid grid-cols-2 gap-2 sm:grid-cols-5">
                  {Object.entries(detailPlan.quotas).map(([key, quota]) => (
                    <div
                      key={key}
                      className="flex flex-col justify-between rounded-xl border border-white/10 bg-[#161822] px-3 py-2.5"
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
                    Workspace pages included in {detailPlan.name} and the tools
                    unlocked inside each page.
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
                            <h5 className="text-xs font-semibold text-white">
                              {group.title}
                            </h5>
                            <p className="mt-0.5 text-[11px] text-slate-400">
                              {group.description}
                            </p>
                          </div>
                          {hasPageGate &&
                            (pageIncluded ? (
                              <span className="inline-flex items-center gap-1.5 rounded-md border border-white/15 bg-white/10 px-2.5 py-1 text-[11px] font-medium text-white">
                                <Check className="h-3 w-3 text-white" />
                                {group.pageLabel} included
                              </span>
                            ) : (
                              <span className="inline-flex items-center rounded-md border border-white/5 bg-white/[0.03] px-2.5 py-1 text-[11px] text-slate-500">
                                {group.pageLabel} not in plan
                              </span>
                            ))}
                        </div>

                        <div className="grid gap-2 p-3.5 sm:grid-cols-2">
                          {sortedItems.map((item) => {
                            const enabled = Boolean(
                              detailPlan.features[item.key],
                            );
                            return (
                              <div
                                key={item.key}
                                className={`flex items-start gap-2.5 rounded-lg border px-3 py-2.5 transition ${
                                  enabled
                                    ? "border-white/10 bg-[#12131a] text-white"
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
                                    <span
                                      className={`text-xs font-medium ${enabled ? "text-white" : "text-slate-500"}`}
                                    >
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
                                  </div>
                                  <p
                                    className={`mt-0.5 text-[11px] leading-4 ${enabled ? "text-slate-400" : "text-slate-600"}`}
                                  >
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
          </div>
        </div>
      )}
    </div>
  );
}
