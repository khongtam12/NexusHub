"use client";

import { useState } from "react";
import {
  Check,
  CheckCircle2,
  Clock3,
  Copy,
  ExternalLink,
  Loader2,
  RefreshCw,
  TriangleAlert,
  X,
} from "lucide-react";
import type { BillingOrder } from "@/services/subscription.service";
import { getBillingOrderStatusMessage } from "@/lib/billing-error";

interface BillingPaymentStatusProps {
  order: BillingOrder;
  refreshing: boolean;
  canceling?: boolean;
  onCheckAgain: () => void;
  onCancelOrder?: () => void;
  onClose: () => void;
  zIndexClass?: string;
}

function money(amountMinor: number, currency: string): string {
  const zeroDecimal = ["VND", "JPY", "KRW"].includes(currency.toUpperCase());
  return new Intl.NumberFormat("vi-VN", {
    style: "currency",
    currency,
    maximumFractionDigits: zeroDecimal ? 0 : 2,
  }).format(zeroDecimal ? amountMinor : amountMinor / 100);
}

export function BillingPaymentStatus({
  order,
  refreshing,
  canceling = false,
  onCheckAgain,
  onCancelOrder,
  onClose,
  zIndexClass = "z-[80]",
}: BillingPaymentStatusProps) {
  const [copiedField, setCopiedField] = useState<string | null>(null);

  const payment = order.latestPayment;
  const paid = order.status === "PAID" && Boolean(order.fulfilledAt);
  const applying = order.status === "PROCESSING";
  const failed = ["PAYMENT_FAILED", "EXPIRED", "NEEDS_REVIEW"].includes(
    order.status,
  );
  const waiting = !paid && !applying && !failed;

  const copyText = async (value: string, label: string) => {
    try {
      await navigator.clipboard.writeText(value);
      setCopiedField(label);
      setTimeout(() => setCopiedField((prev) => (prev === label ? null : prev)), 1800);
    } catch {
      // Ignore clipboard permission errors
    }
  };

  const statusBadge = (() => {
    if (paid) {
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-emerald-500/30 bg-emerald-500/10 px-2.5 py-0.5 text-[10px] font-semibold text-emerald-300">
          <Check className="h-3 w-3 text-white" />
          PAID
        </span>
      );
    }
    if (applying) {
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-indigo-400/30 bg-indigo-500/15 px-2.5 py-0.5 text-[10px] font-semibold text-indigo-300">
          <Loader2 className="h-3 w-3 animate-spin text-white" />
          PROCESSING
        </span>
      );
    }
    if (failed) {
      return (
        <span className="inline-flex items-center gap-1.5 rounded-full border border-amber-500/30 bg-amber-500/10 px-2.5 py-0.5 text-[10px] font-semibold text-amber-300">
          {order.status.replaceAll("_", " ")}
        </span>
      );
    }
    return (
      <span className="inline-flex items-center gap-1.5 rounded-full border border-white/15 bg-white/10 px-2.5 py-0.5 text-[10px] font-semibold text-slate-200">
        <span className="h-1.5 w-1.5 rounded-full bg-white animate-pulse" />
        PENDING PAYMENT
      </span>
    );
  })();

  return (
    <div className={`fixed inset-0 ${zIndexClass} flex items-center justify-center bg-black/80 p-4 backdrop-blur-md`}>
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="payment-status-title"
        className={`flex max-h-[92vh] w-full ${waiting && payment?.qrUrl ? "max-w-2xl" : "max-w-lg"} flex-col overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] text-white shadow-[0_24px_64px_rgba(0,0,0,0.7)]`}
      >
        {/* Modal Header */}
        <header className="flex shrink-0 items-start justify-between gap-4 border-b border-[#1f212e]/80 px-5 py-3.5">
          <div className="flex items-start gap-3.5">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white">
              {paid ? (
                <CheckCircle2 className="h-5 w-5 text-white" />
              ) : failed ? (
                <TriangleAlert className="h-5 w-5 text-white" />
              ) : applying ? (
                <Loader2 className="h-5 w-5 animate-spin text-white" />
              ) : (
                <Clock3 className="h-5 w-5 text-white" />
              )}
            </span>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h2
                  id="payment-status-title"
                  className="text-base font-bold tracking-tight text-white"
                >
                  {paid
                    ? "Plan activated"
                    : applying
                      ? "Payment received"
                      : failed
                        ? "Payment needs attention"
                        : "Complete the bank transfer"}
                </h2>
                {statusBadge}
              </div>
              <p className="mt-1 text-xs leading-5 text-slate-400">
                {paid
                  ? `${order.targetPlanName} is now available in this workspace.`
                  : applying
                    ? "NexusHub confirmed the payment and is applying your plan. Keep this window open for a moment."
                    : failed
                      ? getBillingOrderStatusMessage(order)
                      : "Scan the QR code below with your banking app. This window updates automatically once the transfer is confirmed."}
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            aria-label="Close payment status"
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/5 hover:text-white cursor-pointer"
          >
            <X className="h-4 w-4 text-white" />
          </button>
        </header>

        {/* Modal Body */}
        <div className="space-y-3 overflow-y-auto px-5 py-4">
          <div className={waiting && payment?.qrUrl ? "grid gap-4 sm:grid-cols-[200px_1fr] sm:items-stretch" : ""}>
            {waiting && payment?.qrUrl && (
              <div className="flex flex-col items-center justify-center gap-2.5 rounded-xl border border-white/10 bg-[#161822] p-3.5 text-center">
                <div className="shrink-0 overflow-hidden rounded-xl border border-white/15 bg-white p-2">
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={payment.qrUrl}
                    alt="Bank transfer QR code"
                    className="h-36 w-36 object-contain"
                  />
                </div>
                <div className="space-y-0.5">
                  <p className="text-xs font-semibold text-white">
                    Scan with banking app
                  </p>
                  <p className="text-[10px] leading-4 text-slate-400">
                    Amount &amp; content pre-filled
                  </p>
                </div>
              </div>
            )}

            <dl className="divide-y divide-white/8 overflow-hidden rounded-xl border border-white/10 bg-[#161822] px-4 text-xs">
              <div className="flex items-center justify-between gap-4 py-2.5">
                <dt className="text-slate-400">Order</dt>
                <dd className="flex items-center gap-2 font-semibold text-white">
                  <span className="font-mono text-xs">{order.orderNumber}</span>
                  <button
                    type="button"
                    onClick={() => void copyText(order.orderNumber, "order")}
                    title="Copy order number"
                    className="inline-flex h-6 w-6 items-center justify-center rounded-md border border-white/10 bg-[#12131a] text-white transition hover:bg-white/10 cursor-pointer"
                  >
                    {copiedField === "order" ? (
                      <Check className="h-3 w-3 text-white" />
                    ) : (
                      <Copy className="h-3 w-3 text-white" />
                    )}
                  </button>
                </dd>
              </div>

              <div className="flex items-center justify-between gap-4 py-2.5">
                <dt className="text-slate-400">Plan</dt>
                <dd className="font-semibold text-white">
                  {order.targetPlanName}
                  <span className="ml-1.5 rounded border border-white/10 bg-[#12131a] px-2 py-0.5 text-[10px] font-medium text-slate-300">
                    {order.billingCycle === "ANNUAL" ? "Annual" : "Monthly"}
                  </span>
                </dd>
              </div>

              {((order.discountMinor ?? 0) > 0 || (order.taxMinor ?? 0) > 0) && (
                <>
                  <div className="flex items-center justify-between gap-4 py-2">
                    <dt className="text-slate-400">Subtotal</dt>
                    <dd className="font-medium text-slate-200">
                      {money(order.subtotalMinor ?? order.totalMinor, order.currency)}
                    </dd>
                  </div>
                  {(order.discountMinor ?? 0) > 0 && (
                    <div className="flex items-center justify-between gap-4 py-2">
                      <dt className="text-slate-400">Discount</dt>
                      <dd className="font-medium text-emerald-400">
                        -{money(order.discountMinor ?? 0, order.currency)}
                      </dd>
                    </div>
                  )}
                  {(order.taxMinor ?? 0) > 0 && (
                    <div className="flex items-center justify-between gap-4 py-2">
                      <dt className="text-slate-400">Tax / VAT</dt>
                      <dd className="font-medium text-slate-200">
                        +{money(order.taxMinor ?? 0, order.currency)}
                      </dd>
                    </div>
                  )}
                </>
              )}

              <div className="flex items-center justify-between gap-4 py-2.5">
                <dt className="text-slate-400">
                  {(order.discountMinor ?? 0) > 0 || (order.taxMinor ?? 0) > 0
                    ? "Total"
                    : "Amount"}
                </dt>
                <dd className="text-sm font-bold text-white">
                  {money(order.totalMinor, order.currency)}
                </dd>
              </div>

              <div className="flex items-center justify-between gap-4 py-2.5">
                <dt className="text-slate-400">Status</dt>
                <dd>{statusBadge}</dd>
              </div>
            </dl>
          </div>

          {!paid && !failed && (
            <p className="text-[11px] leading-4 text-slate-400">
              Payment is confirmed automatically by the signed APIpay webhook. Closing this window does not cancel the order.
            </p>
          )}
        </div>

        {/* Modal Footer */}
        <footer className="flex shrink-0 flex-wrap items-center justify-between gap-3 border-t border-[#1f212e]/80 bg-[#161822]/40 px-5 py-3">
          <div>
            {waiting && onCancelOrder && (
              <button
                type="button"
                onClick={onCancelOrder}
                disabled={canceling || refreshing}
                className="inline-flex h-9 items-center justify-center rounded-xl border border-white/10 bg-white/5 px-3 text-xs font-medium text-slate-300 transition hover:bg-white/10 hover:text-white disabled:opacity-50 cursor-pointer"
              >
                {canceling ? "Canceling..." : "Cancel order"}
              </button>
            )}
          </div>

          <div className="flex flex-wrap items-center justify-end gap-2.5">
            {!paid && !failed && (
              <button
                type="button"
                onClick={onCheckAgain}
                disabled={refreshing || canceling}
                className="inline-flex h-9 items-center justify-center gap-1.5 rounded-xl border border-white/10 bg-white/5 px-3.5 text-xs font-semibold text-slate-200 transition hover:bg-white/10 hover:text-white disabled:opacity-50 cursor-pointer"
              >
                <RefreshCw
                  className={`h-3.5 w-3.5 text-white ${refreshing ? "animate-spin" : ""}`}
                />
                Check again
              </button>
            )}

            {waiting && payment?.checkoutUrl && (
              <button
                type="button"
                onClick={() => {
                  const nextWindow = window.open(payment.checkoutUrl!, "_blank");
                  if (nextWindow) nextWindow.opener = null;
                }}
                className="inline-flex h-9 items-center justify-center gap-1.5 rounded-xl bg-indigo-600 px-4 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 cursor-pointer"
              >
                <span>Open payment page</span>
                <ExternalLink className="h-3.5 w-3.5 text-white" />
              </button>
            )}

            {(paid || failed) && (
              <button
                type="button"
                onClick={onClose}
                className="inline-flex h-9 items-center justify-center rounded-xl bg-indigo-600 px-5 text-xs font-semibold text-white shadow-md shadow-indigo-600/20 transition hover:bg-indigo-500 cursor-pointer"
              >
                {paid ? "Done" : "Close"}
              </button>
            )}
          </div>
        </footer>
      </section>
    </div>
  );
}
