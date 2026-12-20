"use client";

import { useEffect, useMemo, useState } from "react";
import {
  Check,
  CheckCircle2,
  Clock3,
  Copy,
  CreditCard,
  ExternalLink,
  Loader2,
  QrCode,
  TriangleAlert,
  X,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  tenantAiTopupService,
  type AiCreditTopupConfig,
  type AiCreditTopupOrder,
} from "@/services/tenant-ai-topup.service";

const vnd = new Intl.NumberFormat("vi-VN", {
  style: "currency",
  currency: "VND",
  maximumFractionDigits: 0,
});
const intFmt = new Intl.NumberFormat("en");
const localDate = new Intl.DateTimeFormat(undefined, {
  dateStyle: "medium",
  timeStyle: "short",
});

const DEFAULT_STOPS = [1_000, 5_000, 20_000, 50_000, 100_000, 500_000];
const SLIDER_RESOLUTION = 1000;
const AVG_CREDITS_PER_AI_REPLY = 13;

function parseUtcDate(value: string): Date {
  return /(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? new Date(value) : new Date(`${value}Z`);
}

function generateIdempotencyKey() {
  if (typeof crypto !== "undefined" && typeof crypto.randomUUID === "function") {
    return `topup-${crypto.randomUUID()}`;
  }
  return `topup-${Date.now()}-${Math.random().toString(36).slice(2, 10)}`;
}

function formatCompactStop(value: number): string {
  if (value >= 1_000) {
    const k = value / 1_000;
    return Number.isInteger(k) ? `${k}k` : `${k.toFixed(1)}k`;
  }
  return intFmt.format(value);
}

function buildTimelineStops(minCredits: number, maxCredits: number, stepCredits: number): number[] {
  const stops = new Set<number>([minCredits, maxCredits]);
  for (const s of DEFAULT_STOPS) {
    if (s > minCredits && s < maxCredits && s % stepCredits === 0) {
      stops.add(s);
    }
  }
  return Array.from(stops).sort((a, b) => a - b);
}

function creditsToSliderPos(credits: number, stops: number[]): number {
  if (stops.length < 2) return 0;
  const clamped = Math.min(Math.max(credits, stops[0]), stops[stops.length - 1]);
  const segments = stops.length - 1;
  for (let i = 0; i < segments; i++) {
    const start = stops[i];
    const end = stops[i + 1];
    if (clamped <= end) {
      const ratio = end === start ? 0 : (clamped - start) / (end - start);
      return Math.round(((i + ratio) / segments) * SLIDER_RESOLUTION);
    }
  }
  return SLIDER_RESOLUTION;
}

function sliderPosToCredits(pos: number, stops: number[], stepCredits: number): number {
  if (stops.length < 2) return stops[0] ?? stepCredits;
  const segments = stops.length - 1;
  const scaled = (Math.min(Math.max(pos, 0), SLIDER_RESOLUTION) / SLIDER_RESOLUTION) * segments;
  const idx = Math.min(Math.floor(scaled), segments - 1);
  const ratio = scaled - idx;
  const raw = stops[idx] + ratio * (stops[idx + 1] - stops[idx]);
  const snapped = Math.round(raw / stepCredits) * stepCredits;
  return Math.min(Math.max(snapped, stops[0]), stops[stops.length - 1]);
}

interface BuyAiCreditsModalProps {
  tenantId: string;
  open: boolean;
  onClose: () => void;
  onCompleted: () => void;
}

export function BuyAiCreditsModal({ tenantId, open, onClose, onCompleted }: BuyAiCreditsModalProps) {
  const [config, setConfig] = useState<AiCreditTopupConfig | null>(null);
  const [loadingConfig, setLoadingConfig] = useState(false);
  const [creditsInput, setCreditsInput] = useState("5000");
  const [submitting, setSubmitting] = useState(false);
  const [simulating, setSimulating] = useState(false);
  const [order, setOrder] = useState<AiCreditTopupOrder | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!open) return;
    setOrder(null);
    setError(null);
    setCopied(false);
    setLoadingConfig(true);
    const controller = new AbortController();
    void tenantAiTopupService.getConfig(tenantId, controller.signal).then(
      (data) => {
        if (!controller.signal.aborted) {
          setConfig(data);
          const initial = data.presets.includes(5000)
            ? 5000
            : data.presets[0] ?? data.minCredits;
          setCreditsInput(String(initial));
          setLoadingConfig(false);
        }
      },
      () => {
        if (!controller.signal.aborted) {
          setError("Could not load AI credit top-up settings.");
          setLoadingConfig(false);
        }
      },
    );
    return () => controller.abort();
  }, [open, tenantId]);

  useEffect(() => {
    if (!open || !order || order.status !== "PENDING") return;
    const orderId = order.id;
    const timer = window.setInterval(() => {
      void tenantAiTopupService.getOrder(tenantId, orderId).then(
        (updated) => {
          setOrder(updated);
          if (updated.status === "PAID") {
            toast.success(`Added ${intFmt.format(updated.creditsAmount)} AI credits to your workspace.`);
            onCompleted();
          }
        },
        () => {},
      );
    }, 3000);
    return () => window.clearInterval(timer);
  }, [open, order?.id, order?.status, tenantId, onCompleted]);

  const minCredits = config?.minCredits ?? 1_000;
  const maxCredits = config?.maxCredits ?? 500_000;
  const stepCredits = config?.stepCredits ?? 1_000;
  const unitPrice = config?.unitPricePer1kVnd ?? 50_000;

  const timelineStops = useMemo(
    () => buildTimelineStops(minCredits, maxCredits, stepCredits),
    [minCredits, maxCredits, stepCredits],
  );

  if (!open) return null;

  const parsedCredits = Number.parseInt(creditsInput, 10);
  const isValidAmount =
    Number.isFinite(parsedCredits) &&
    parsedCredits >= minCredits &&
    parsedCredits <= maxCredits &&
    parsedCredits % stepCredits === 0;
  const estimatedVnd = isValidAmount ? (parsedCredits * unitPrice) / 1_000 : 0;
  const sliderPos = creditsToSliderPos(
    Number.isFinite(parsedCredits) ? parsedCredits : minCredits,
    timelineStops,
  );
  const sliderPercent = (sliderPos / SLIDER_RESOLUTION) * 100;

  async function handleCreateOrder() {
    if (!isValidAmount || submitting) return;
    setSubmitting(true);
    setError(null);
    try {
      const created = await tenantAiTopupService.createOrder(
        tenantId,
        parsedCredits,
        generateIdempotencyKey(),
      );
      setOrder(created);
    } catch (err: unknown) {
      const message =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Could not create top-up order.";
      setError(message);
    } finally {
      setSubmitting(false);
    }
  }

  async function handleMockPay() {
    if (!order || simulating) return;
    setSimulating(true);
    setError(null);
    try {
      const paid = await tenantAiTopupService.mockPayOrder(tenantId, order.id);
      setOrder(paid);
      if (paid.status === "PAID") {
        toast.success(`Added ${intFmt.format(paid.creditsAmount)} AI credits to your workspace.`);
        onCompleted();
      }
    } catch (err: unknown) {
      const message =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Could not simulate payment.";
      setError(message);
    } finally {
      setSimulating(false);
    }
  }

  function handleCopyContent(text: string) {
    void navigator.clipboard?.writeText(text);
    setCopied(true);
    window.setTimeout(() => setCopied(false), 1800);
    toast.success("Copied transfer reference.");
  }

  const paid = order?.status === "PAID";
  const failed = order ? ["EXPIRED", "CANCELED", "MANUAL_REVIEW"].includes(order.status) : false;

  return (
    <div className="fixed inset-0 z-[80] flex items-center justify-center bg-black/75 p-4 backdrop-blur-xs">
      <section
        role="dialog"
        aria-modal="true"
        aria-labelledby="buy-ai-credits-title"
        className={`flex max-h-[92vh] w-full ${order && !paid && order.qrUrl ? "max-w-2xl" : "max-w-lg"} flex-col overflow-hidden rounded-2xl border border-[#1f212e]/80 bg-[#12131a] text-white shadow-[0_24px_64px_rgba(0,0,0,0.7)]`}
      >
        <header className="flex shrink-0 items-start justify-between gap-4 border-b border-[#1f212e]/80 px-5 py-4">
          <div className="flex items-start gap-3.5">
            <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl border border-white/10 bg-[#161822] text-white">
              {paid ? (
                <CheckCircle2 className="h-5 w-5 text-emerald-400" />
              ) : failed ? (
                <TriangleAlert className="h-5 w-5 text-amber-400" />
              ) : order ? (
                <Clock3 className="h-5 w-5 text-white" />
              ) : (
                <CreditCard className="h-5 w-5 text-white" />
              )}
            </span>
            <div>
              <div className="flex flex-wrap items-center gap-2">
                <h2 id="buy-ai-credits-title" className="text-base font-bold tracking-tight text-white">
                  {paid
                    ? "Credits added"
                    : order
                      ? "Complete the bank transfer"
                      : "Buy AI credits"}
                </h2>
                {order && (
                  <span
                    className={`inline-flex items-center gap-1 rounded-full border px-2.5 py-0.5 text-[10px] font-semibold ${
                      paid
                        ? "border-emerald-500/30 bg-emerald-500/10 text-emerald-300"
                        : failed
                          ? "border-amber-500/30 bg-amber-500/10 text-amber-300"
                          : "border-indigo-400/30 bg-indigo-500/15 text-indigo-300"
                    }`}
                  >
                    {order.status}
                  </span>
                )}
              </div>
              <p className="mt-1 text-xs leading-5 text-slate-400">
                {paid
                  ? "Your additional AI credits are active immediately for this billing period."
                  : order
                    ? order.providerSandbox
                      ? "Scan the QR code or open the APIpay Sandbox page below. This window updates automatically."
                      : "Scan the QR code below with your banking app. This window updates automatically once the transfer is confirmed."
                    : "Drag the timeline or enter an exact amount. Credits apply to your current billing period."}
              </p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="rounded-lg p-1.5 text-slate-400 transition hover:bg-white/5 hover:text-white cursor-pointer"
            aria-label="Close"
          >
            <X className="h-4 w-4 text-white" />
          </button>
        </header>

        <div className="space-y-4 overflow-y-auto px-5 py-4">
          {loadingConfig && (
            <p className="flex items-center gap-2 text-sm text-slate-400">
              <Loader2 className="h-4 w-4 animate-spin text-indigo-400" /> Loading pricing…
            </p>
          )}

          {error && (
            <div
              role="alert"
              className="rounded-xl border border-rose-500/30 bg-rose-500/10 px-3.5 py-2.5 text-xs text-rose-200"
            >
              {error}
            </div>
          )}

          {!loadingConfig && config && !order && (
            <>
              {!config.eligibleToPurchase ? (
                <p className="rounded-xl border border-amber-500/30 bg-amber-500/10 px-3.5 py-3 text-sm text-amber-200">
                  Your workspace is currently not eligible to purchase add-on credits ({config.ineligibleReason}).
                </p>
              ) : (
                <>
                  {/* Timeline Slider */}
                  <div className="space-y-3 rounded-xl border border-[#1f212e]/80 bg-[#161822] p-4">
                    <div className="flex items-baseline justify-between gap-2">
                      <div>
                        <span className="text-xs font-medium text-slate-400">Selected credits</span>
                        {isValidAmount && (
                          <p className="mt-0.5 text-[11px] text-indigo-300">
                            ~{intFmt.format(Math.max(1, Math.round(parsedCredits / AVG_CREDITS_PER_AI_REPLY)))} AI replies
                          </p>
                        )}
                      </div>
                      <span className="text-xl font-bold tabular-nums text-white">
                        {isValidAmount ? intFmt.format(parsedCredits) : "—"}
                        <span className="ml-1.5 text-xs font-normal text-slate-400">credits</span>
                      </span>
                    </div>

                    <div className="pt-1">
                      <input
                        type="range"
                        aria-label="Select AI credits amount"
                        min={0}
                        max={SLIDER_RESOLUTION}
                        step={1}
                        value={sliderPos}
                        onChange={(e) => {
                          const next = sliderPosToCredits(
                            Number(e.target.value),
                            timelineStops,
                            stepCredits,
                          );
                          setCreditsInput(String(next));
                        }}
                        style={{
                          background: `linear-gradient(to right, #6366f1 0%, #6366f1 ${sliderPercent}%, #27293a ${sliderPercent}%, #27293a 100%)`,
                        }}
                        className="h-2 w-full cursor-pointer appearance-none rounded-full accent-indigo-500"
                      />
                      <div className="mt-2 flex items-center justify-between">
                        {timelineStops.map((stop) => {
                          const active = parsedCredits === stop;
                          return (
                            <button
                              key={stop}
                              type="button"
                              onClick={() => setCreditsInput(String(stop))}
                              className={`rounded px-1.5 py-0.5 text-[11px] tabular-nums transition cursor-pointer ${
                                active
                                  ? "bg-indigo-500/20 font-semibold text-indigo-300"
                                  : "text-slate-500 hover:text-slate-200"
                              }`}
                            >
                              {formatCompactStop(stop)}
                            </button>
                          );
                        })}
                      </div>
                    </div>
                  </div>

                  {/* Custom numeric input */}
                  <div className="space-y-1.5">
                    <label htmlFor="custom-credits-input" className="block text-xs font-medium text-slate-300">
                      Exact amount (step {intFmt.format(stepCredits)})
                    </label>
                    <input
                      id="custom-credits-input"
                      type="number"
                      min={minCredits}
                      max={maxCredits}
                      step={stepCredits}
                      value={creditsInput}
                      onChange={(e) => setCreditsInput(e.target.value)}
                      className="w-full rounded-xl border border-[#1f212e] bg-[#161822] px-3.5 py-2.5 text-sm tabular-nums text-white transition focus:border-indigo-500 focus:outline-none"
                    />
                    {!isValidAmount && (
                      <p className="text-xs text-amber-300">
                        Enter a multiple of {intFmt.format(stepCredits)} between {intFmt.format(minCredits)} and{" "}
                        {intFmt.format(maxCredits)}.
                      </p>
                    )}
                  </div>

                  {/* Pricing summary */}
                  <div className="space-y-2 rounded-xl border border-[#1f212e]/80 bg-[#161822] p-4 text-xs">
                    <div className="flex justify-between text-slate-400">
                      <span>Unit price</span>
                      <span className="tabular-nums text-slate-200">{vnd.format(unitPrice)} / 1,000 credits</span>
                    </div>
                    <div className="flex justify-between border-t border-[#1f212e] pt-2 text-sm font-semibold text-white">
                      <span>Total payment</span>
                      <span className="tabular-nums">{vnd.format(estimatedVnd)}</span>
                    </div>
                    {config.currentPeriodEnd && (
                      <p className="text-[11px] text-slate-400">
                        Valid until {localDate.format(parseUtcDate(config.currentPeriodEnd))} (end of current billing
                        period).
                      </p>
                    )}
                  </div>

                  <div className="flex justify-end gap-2.5 pt-1">
                    <button
                      type="button"
                      onClick={onClose}
                      className="rounded-xl border border-[#1f212e] bg-[#161822] px-4 py-2 text-xs font-medium text-slate-300 transition hover:bg-white/5 hover:text-white cursor-pointer"
                    >
                      Cancel
                    </button>
                    <button
                      type="button"
                      disabled={!isValidAmount || submitting}
                      onClick={() => void handleCreateOrder()}
                      className="inline-flex items-center gap-1.5 rounded-xl bg-indigo-600 px-4 py-2 text-xs font-semibold text-white transition hover:bg-indigo-500 disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer"
                    >
                      {submitting && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                      Continue to payment
                    </button>
                  </div>
                </>
              )}
            </>
          )}

          {order && (
            <div className="space-y-4">
              {paid ? (
                <div className="flex flex-col items-center gap-2.5 rounded-xl border border-emerald-500/30 bg-emerald-500/10 p-6 text-center">
                  <CheckCircle2 className="h-9 w-9 text-emerald-400" />
                  <p className="text-sm font-semibold text-white">Payment confirmed</p>
                  <p className="text-xs text-slate-300">
                    +{intFmt.format(order.creditsAmount)} AI credits added (Order {order.orderNumber}).
                  </p>
                  <button
                    type="button"
                    onClick={onClose}
                    className="mt-2 rounded-xl bg-indigo-600 px-5 py-2 text-xs font-semibold text-white hover:bg-indigo-500 cursor-pointer"
                  >
                    Done
                  </button>
                </div>
              ) : (
                <>
                  <div className={order.qrUrl ? "grid gap-4 sm:grid-cols-[200px_1fr] sm:items-stretch" : "space-y-3"}>
                    <div className="flex flex-col items-center justify-center rounded-xl border border-[#1f212e]/80 bg-[#161822] p-3">
                      {order.qrUrl ? (
                        <img
                          src={order.qrUrl}
                          alt={`QR payment for ${order.orderNumber}`}
                          className="h-44 w-44 rounded-lg bg-white p-1.5"
                        />
                      ) : (
                        <div className="flex h-36 w-36 flex-col items-center justify-center gap-1.5 rounded-lg border border-dashed border-[#2b2e40] text-slate-400">
                          <QrCode className="h-8 w-8" />
                          <span className="text-[11px]">Mock / Sandbox</span>
                        </div>
                      )}
                    </div>

                    <div className="flex flex-col justify-between gap-3 rounded-xl border border-[#1f212e]/80 bg-[#161822] p-4 text-xs">
                      <div className="space-y-2">
                        <div className="flex justify-between gap-2">
                          <span className="text-slate-400">Order</span>
                          <span className="font-mono text-white">{order.orderNumber}</span>
                        </div>
                        <div className="flex justify-between gap-2">
                          <span className="text-slate-400">Amount</span>
                          <span className="font-semibold tabular-nums text-white">{vnd.format(order.amountVnd)}</span>
                        </div>
                        <div className="flex justify-between gap-2">
                          <span className="text-slate-400">Credits</span>
                          <span className="tabular-nums text-indigo-300">+{intFmt.format(order.creditsAmount)}</span>
                        </div>
                        {order.paymentContent && (
                          <div className="flex items-center justify-between gap-2 border-t border-[#1f212e] pt-2">
                            <span className="text-slate-400">Reference</span>
                            <button
                              type="button"
                              onClick={() => handleCopyContent(order.paymentContent!)}
                              className="inline-flex items-center gap-1.5 font-mono text-indigo-300 hover:text-indigo-200 cursor-pointer"
                            >
                              {order.paymentContent}
                              {copied ? <Check className="h-3.5 w-3.5 text-emerald-400" /> : <Copy className="h-3.5 w-3.5" />}
                            </button>
                          </div>
                        )}
                      </div>

                      {order.providerSandbox && order.checkoutUrl && order.status === "PENDING" && (
                        <a
                          href={order.checkoutUrl}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="inline-flex w-full items-center justify-center gap-1.5 rounded-xl bg-indigo-600 px-3.5 py-2 text-xs font-semibold text-white transition hover:bg-indigo-500"
                        >
                          Open APIpay Sandbox payment page
                          <ExternalLink className="h-3.5 w-3.5" aria-hidden />
                        </a>
                      )}
                    </div>
                  </div>

                  <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                    <span className="flex items-center gap-1.5 text-xs text-slate-400">
                      <Loader2 className="h-3.5 w-3.5 animate-spin text-indigo-400" /> Waiting for confirmation…
                    </span>
                    <div className="flex gap-2">
                      {config?.mockConfirmEnabled && order.status === "PENDING" && (
                        <button
                          type="button"
                          disabled={simulating}
                          onClick={() => void handleMockPay()}
                          className="inline-flex items-center gap-1.5 rounded-xl bg-emerald-600 px-3.5 py-2 text-xs font-semibold text-white hover:bg-emerald-500 disabled:opacity-50 cursor-pointer"
                        >
                          {simulating && <Loader2 className="h-3.5 w-3.5 animate-spin" />}
                          Simulate payment
                        </button>
                      )}
                      <button
                        type="button"
                        onClick={onClose}
                        className="rounded-xl border border-[#1f212e] bg-[#161822] px-3.5 py-2 text-xs font-medium text-slate-300 hover:bg-white/5 hover:text-white cursor-pointer"
                      >
                        Close
                      </button>
                    </div>
                  </div>
                </>
              )}
            </div>
          )}
        </div>
      </section>
    </div>
  );
}
