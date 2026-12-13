"use client";

import { useCallback, useEffect, useState } from "react";
import { Alert, Skeleton } from "antd";
import {
  AlertTriangle,
  CalendarClock,
  CreditCard,
  Lock,
  RefreshCw,
  Unlock,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import { ReasonConfirmModal } from "@/components/admin/reason-confirm-modal";
import { ApiError } from "@/services/api";
import {
  adminTenantService,
  type AdminTenantSubscriptionResponse,
} from "@/services/admin-tenant.service";

interface TenantSubscriptionCardProps {
  tenantId: string;
  isSuperAdmin: boolean;
  onUpdated?: () => void;
}

const SUBSCRIPTION_STATUS_STYLE: Record<string, string> = {
  ACTIVE: "border-emerald-500/30 bg-emerald-500/10 text-emerald-300",
  TRIAL: "border-sky-500/30 bg-sky-500/10 text-sky-300",
  PAST_DUE: "border-amber-500/30 bg-amber-500/10 text-amber-200",
  CANCELED: "border-amber-500/30 bg-amber-500/10 text-amber-200",
  EXPIRED: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  SUSPENDED: "border-red-500/35 bg-red-500/15 text-red-300",
  NOT_CONFIGURED: "border-white/[0.12] bg-white/[0.04] text-[#9BA3B2]",
};

const ACCESS_MODE_META: Record<string, { label: string; badge: string }> = {
  FULL: {
    label: "Full access",
    badge: "border-emerald-500/25 bg-emerald-500/10 text-emerald-300",
  },
  EXPIRED_RECOVERY: {
    label: "Expired recovery",
    badge: "border-rose-500/30 bg-rose-500/10 text-rose-300",
  },
  SUSPENDED_LOCKED: {
    label: "Suspended locked",
    badge: "border-red-500/35 bg-red-500/15 text-red-300",
  },
  NOT_CONFIGURED: {
    label: "Not configured",
    badge: "border-white/[0.12] bg-white/[0.04] text-[#9BA3B2]",
  },
};

function formatTimestamp(value: string | null | undefined): string {
  if (!value) return "—";
  const hasTz = /(?:Z|[+-]\d{2}:?\d{2})$/.test(value);
  const date = new Date(hasTz ? value : `${value}Z`);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString("vi-VN");
}

export function TenantSubscriptionCard({
  tenantId,
  isSuperAdmin,
  onUpdated,
}: TenantSubscriptionCardProps) {
  const [data, setData] = useState<AdminTenantSubscriptionResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [actionModal, setActionModal] = useState<"suspend" | "lift" | null>(null);
  const [submitting, setSubmitting] = useState(false);

  useEffect(() => {
    let cancelled = false;
    adminTenantService
      .getSubscription(tenantId)
      .then((result) => {
        if (cancelled) return;
        setData(result);
        setError(null);
      })
      .catch((err) => {
        if (cancelled) return;
        const message =
          err instanceof ApiError
            ? err.message
            : "Couldn't load subscription details right now.";
        setError(message);
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [tenantId]);

  const handleRefresh = useCallback(async () => {
    setRefreshing(true);
    setError(null);
    try {
      const result = await adminTenantService.getSubscription(tenantId);
      setData(result);
    } catch (err) {
      const message =
        err instanceof ApiError
          ? err.message
          : "Couldn't load subscription details right now.";
      setError(message);
    } finally {
      setRefreshing(false);
    }
  }, [tenantId]);

  const statusBadge =
    SUBSCRIPTION_STATUS_STYLE[data?.effectiveStatus ?? "NOT_CONFIGURED"] ??
    SUBSCRIPTION_STATUS_STYLE.NOT_CONFIGURED;
  const accessMeta =
    ACCESS_MODE_META[data?.accessMode ?? "NOT_CONFIGURED"] ??
    ACCESS_MODE_META.NOT_CONFIGURED;
  const unavailableCount =
    data?.quotas.filter((item) => !item.available).length ?? 0;

  const isSuspended = data?.overview?.storedStatus === "SUSPENDED";

  const handleConfirmAction = async (reason: string) => {
    if (!actionModal) return;
    setSubmitting(true);
    try {
      const updated =
        actionModal === "suspend"
          ? await adminTenantService.suspendSubscription(tenantId, reason)
          : await adminTenantService.liftSubscriptionSuspension(tenantId, reason);
      setData(updated);
      setActionModal(null);
      toast.success(
        actionModal === "suspend"
          ? "Workspace subscription suspended"
          : `Suspension lifted (status: ${updated.effectiveStatus})`,
      );
      onUpdated?.();
    } catch (err) {
      toast.error(
        err instanceof ApiError
          ? err.message
          : "Couldn't update subscription status right now.",
      );
    } finally {
      setSubmitting(false);
    }
  };

  return (
    <section className="rounded-xl border border-white/[0.08] bg-[#111318]">
      <div className="flex flex-wrap items-center justify-between gap-2 border-b border-white/[0.06] px-5 py-4">
        <div className="flex flex-wrap items-center gap-2">
          <CreditCard className="h-4 w-4 text-[#9BA3B2]" />
          <h2 className="text-sm font-semibold text-[#F5F6F8]">
            Subscription &amp; Quotas
          </h2>
          {data && (
            <>
              <span
                className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-semibold ${statusBadge}`}
              >
                {data.effectiveStatus}
              </span>
              <span
                className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-medium ${accessMeta.badge}`}
              >
                {accessMeta.label}
              </span>
            </>
          )}
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {isSuperAdmin && data?.configured && !loading && (
            isSuspended ? (
              <button
                type="button"
                onClick={() => setActionModal("lift")}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-1 text-xs font-medium text-emerald-300 transition hover:bg-emerald-500/20"
              >
                <Unlock className="h-3.5 w-3.5" />
                Lift suspension
              </button>
            ) : (
              <button
                type="button"
                onClick={() => setActionModal("suspend")}
                className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-rose-500/30 bg-rose-500/10 px-2.5 py-1 text-xs font-medium text-rose-300 transition hover:bg-rose-500/20"
              >
                <Lock className="h-3.5 w-3.5" />
                Suspend subscription
              </button>
            )
          )}
          <button
            type="button"
            onClick={() => void handleRefresh()}
            disabled={loading || refreshing}
            className="inline-flex cursor-pointer items-center gap-1.5 rounded-lg border border-white/[0.08] bg-white/[0.03] px-2.5 py-1 text-xs text-[#D1D7E0] transition hover:bg-white/[0.07] disabled:cursor-not-allowed disabled:opacity-50"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${refreshing ? "animate-spin" : ""}`} />
            Refresh
          </button>
        </div>
      </div>

      <div className="flex flex-col gap-4 p-5">
        {loading ? (
          <Skeleton active paragraph={{ rows: 4 }} />
        ) : error ? (
          <Alert
            type="error"
            showIcon
            title="Failed to load subscription snapshot"
            description={error}
          />
        ) : !data || !data.configured || !data.overview ? (
          <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] px-4 py-3 text-xs text-[#9BA3B2]">
            No subscription record is configured for this tenant yet (read-only view does not auto-initialize a trial).
          </div>
        ) : (
          <>
            <div className="grid grid-cols-1 gap-x-6 gap-y-3 rounded-lg border border-white/[0.06] bg-white/[0.02] p-4 text-xs sm:grid-cols-2">
              <div className="flex items-center justify-between gap-2">
                <span className="text-[#6B7280]">Current plan</span>
                <span className="font-semibold text-[#F5F6F8]">
                  {data.overview.planName} ({data.overview.planCode} v{data.overview.planVersion})
                </span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[#6B7280]">Billing cycle</span>
                <span className="font-medium text-[#D1D7E0]">
                  {data.overview.billingCycle ?? "Trial"}
                </span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[#6B7280]">Stored status</span>
                <span className="font-medium text-[#D1D7E0]">
                  {data.overview.storedStatus}
                  {data.overview.suspendedFromStatus
                    ? ` (from ${data.overview.suspendedFromStatus})`
                    : data.overview.storedStatus !== data.effectiveStatus
                      ? ` (effective: ${data.effectiveStatus})`
                      : ""}
                </span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[#6B7280]">
                  {data.overview.storedStatus === "TRIAL"
                    ? "Trial started"
                    : "Current period start"}
                </span>
                <span className="font-medium text-[#D1D7E0]">
                  {formatTimestamp(
                    data.overview.storedStatus === "TRIAL"
                      ? data.overview.trialStartedAt
                      : data.overview.currentPeriodStart,
                  )}
                </span>
              </div>
              <div className="flex items-center justify-between gap-2">
                <span className="text-[#6B7280]">
                  {data.overview.storedStatus === "TRIAL"
                    ? "Trial ends"
                    : "Current period end"}
                </span>
                <span className="font-medium text-[#D1D7E0]">
                  {formatTimestamp(
                    data.overview.storedStatus === "TRIAL"
                      ? data.overview.trialEndsAt
                      : data.overview.currentPeriodEnd,
                  )}
                </span>
              </div>
            </div>

            {data.scheduledChange && (
              <div className="flex items-start gap-2.5 rounded-lg border border-amber-500/25 bg-amber-500/10 px-4 py-3 text-xs text-amber-100">
                <CalendarClock className="mt-0.5 h-4 w-4 shrink-0 text-amber-300" />
                <div>
                  <p className="font-semibold text-amber-200">
                    Scheduled {data.scheduledChange.changeType.toLowerCase()} to{" "}
                    {data.scheduledChange.targetPlanCode} (
                    {data.scheduledChange.targetBillingCycle})
                  </p>
                  <p className="mt-0.5 text-[11px] text-amber-100/80">
                    Effective at {formatTimestamp(data.scheduledChange.effectiveAt)} ·
                    Effective quota limits below already reflect any scheduled downgrade cap.
                  </p>
                </div>
              </div>
            )}

            {unavailableCount > 0 && (
              <div className="flex items-center gap-2 rounded-lg border border-amber-500/20 bg-amber-500/8 px-3.5 py-2 text-[11px] text-amber-200">
                <AlertTriangle className="h-3.5 w-3.5 shrink-0 text-amber-300" />
                <span>
                  Live usage for {unavailableCount} quota metric
                  {unavailableCount > 1 ? "s" : ""} is currently unavailable from downstream services.
                </span>
              </div>
            )}

            <div className="overflow-hidden rounded-lg border border-white/[0.06]">
              <table className="w-full text-left text-xs">
                <thead className="border-b border-white/[0.06] bg-white/[0.02] text-[11px] uppercase tracking-wider text-[#6B7280]">
                  <tr>
                    <th className="px-4 py-2.5 font-medium">Quota</th>
                    <th className="px-4 py-2.5 font-medium">Current usage</th>
                    <th className="px-4 py-2.5 font-medium">Effective limit</th>
                    <th className="px-4 py-2.5 font-medium text-right">State</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-white/[0.05]">
                  {data.quotas.map((item) => (
                    <tr key={item.quotaKey} className="hover:bg-white/[0.02]">
                      <td className="px-4 py-2.5 font-medium text-[#E5E7EB]">
                        {item.label}
                      </td>
                      <td className="px-4 py-2.5 text-[#D1D7E0]">
                        {item.available && item.used !== null ? (
                          <span>
                            {item.used.toLocaleString("en-US")} {item.unit}
                          </span>
                        ) : (
                          <span className="text-amber-300/90">Unavailable</span>
                        )}
                      </td>
                      <td className="px-4 py-2.5 text-[#9BA3B2]">
                        {item.unlimited
                          ? "Unlimited"
                          : item.limit !== null
                            ? `${item.limit.toLocaleString("en-US")} ${item.unit}`
                            : "—"}
                      </td>
                      <td className="px-4 py-2.5 text-right">
                        {!item.available ? (
                          <span className="inline-flex rounded-md border border-amber-500/25 bg-amber-500/10 px-2 py-0.5 text-[11px] font-medium text-amber-200">
                            Unavailable
                          </span>
                        ) : item.exceeded ? (
                          <span className="inline-flex rounded-md border border-rose-500/30 bg-rose-500/15 px-2 py-0.5 text-[11px] font-semibold text-rose-300">
                            Over limit
                          </span>
                        ) : (
                          <span className="inline-flex rounded-md border border-emerald-500/25 bg-emerald-500/10 px-2 py-0.5 text-[11px] font-medium text-emerald-300">
                            Within limit
                          </span>
                        )}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </>
        )}
      </div>

      <ReasonConfirmModal
        open={actionModal === "suspend"}
        title="Suspend workspace subscription"
        description={
          <div className="space-y-1.5 text-xs text-[#9BA3B2]">
            <p>
              Suspending locks workspace operations and self-service billing. The billing or trial clock continues running while suspended.
            </p>
            <p>
              Any scheduled plan change or incoming payment is held until suspension is lifted.
            </p>
          </div>
        }
        confirmText="Suspend subscription"
        danger
        loading={submitting}
        onCancel={() => setActionModal(null)}
        onConfirm={(reason) => void handleConfirmAction(reason)}
      />

      <ReasonConfirmModal
        open={actionModal === "lift"}
        title="Lift subscription suspension"
        description={
          <div className="space-y-1.5 text-xs text-[#9BA3B2]">
            <p>
              Restores the prior status based on the current clock (if the trial or billing period ended while suspended, status becomes EXPIRED for owner recovery).
            </p>
            <p>
              Any due scheduled change or deferred paid order will be reconciled once. Previously cancelled SLA targets and paused outbound campaigns do not auto-resume.
            </p>
          </div>
        }
        confirmText="Lift suspension"
        loading={submitting}
        onCancel={() => setActionModal(null)}
        onConfirm={(reason) => void handleConfirmAction(reason)}
      />
    </section>
  );
}

