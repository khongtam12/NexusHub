"use client";

import { useCallback, useEffect, useState } from "react";
import { Alert, Drawer, Input, InputNumber } from "antd";
import { Coins, Pencil, RefreshCw } from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  adminPlanService,
  type AdminAiCreditTopupPricingResponse,
} from "@/services/admin-plan.service";

const ESTIMATED_RAW_API_COST_PER_1K_VND = 26_000;

function formatVnd(amount: number): string {
  return new Intl.NumberFormat("vi-VN").format(amount) + " ₫";
}

function formatInt(value: number): string {
  return new Intl.NumberFormat("en").format(value);
}

function parseUtcDate(value: string): Date {
  return /(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? new Date(value) : new Date(`${value}Z`);
}

function formatLocalDateTime(value: string): string {
  return new Intl.DateTimeFormat(undefined, {
    dateStyle: "medium",
    timeStyle: "short",
  }).format(parseUtcDate(value));
}

export function AdminAiCreditPricingCard({ isSuperAdmin }: { isSuperAdmin: boolean }) {
  const [pricing, setPricing] = useState<AdminAiCreditTopupPricingResponse | null>(null);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [drawerOpen, setDrawerOpen] = useState(false);
  const [unitPrice, setUnitPrice] = useState<number | null>(50_000);
  const [minCredits, setMinCredits] = useState<number | null>(1_000);
  const [maxCredits, setMaxCredits] = useState<number | null>(500_000);
  const [stepCredits, setStepCredits] = useState<number | null>(1_000);
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);

  const loadPricing = useCallback(async () => {
    setLoading(true);
    setError(null);
    try {
      const data = await adminPlanService.getAiTopupPricing();
      setPricing(data);
    } catch (err: unknown) {
      setError(err instanceof Error ? err.message : "Could not load AI credit top-up pricing.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    void loadPricing();
  }, [loadPricing]);

  function openEditor() {
    if (!pricing) return;
    setUnitPrice(pricing.unitPricePer1kVnd);
    setMinCredits(pricing.minCredits);
    setMaxCredits(pricing.maxCredits);
    setStepCredits(pricing.stepCredits);
    setReason("");
    setDrawerOpen(true);
  }

  async function handleSave() {
    if (!isSuperAdmin || saving) return;
    if (!unitPrice || unitPrice < 1_000) {
      toast.error("Unit price must be at least 1,000 ₫ per 1,000 credits.");
      return;
    }
    if (!stepCredits || stepCredits < 100 || stepCredits % 100 !== 0) {
      toast.error("Step credits must be a multiple of 100.");
      return;
    }
    if (!minCredits || minCredits < 1_000 || minCredits % stepCredits !== 0) {
      toast.error("Min credits must be at least 1,000 and divisible by step credits.");
      return;
    }
    if (!maxCredits || maxCredits < minCredits || maxCredits % stepCredits !== 0) {
      toast.error("Max credits must be >= min credits and divisible by step credits.");
      return;
    }
    if (!reason.trim()) {
      toast.error("Please enter a reason for the audit log.");
      return;
    }

    setSaving(true);
    try {
      const updated = await adminPlanService.updateAiTopupPricing({
        unitPricePer1kVnd: unitPrice,
        minCredits,
        maxCredits,
        stepCredits,
        reason: reason.trim(),
      });
      setPricing(updated);
      setDrawerOpen(false);
      toast.success("AI credit top-up pricing updated immediately.");
    } catch (err: unknown) {
      const msg =
        (err as { response?: { data?: { message?: string } } })?.response?.data?.message ||
        "Could not update AI credit pricing.";
      toast.error(msg);
    } finally {
      setSaving(false);
    }
  }

  const marginPct =
    unitPrice && unitPrice > 0
      ? Math.round(((unitPrice - ESTIMATED_RAW_API_COST_PER_1K_VND) / unitPrice) * 100)
      : null;

  return (
    <section className="mt-6 rounded-xl border border-white/[0.08] bg-[#141720] p-5">
      <div className="flex flex-wrap items-start justify-between gap-4 border-b border-white/[0.06] pb-4">
        <div className="flex items-start gap-3">
          <span className="flex h-9 w-9 shrink-0 items-center justify-center rounded-lg border border-white/[0.1] bg-white/[0.04] text-[#F5F6F8]">
            <Coins className="h-4 w-4" aria-hidden />
          </span>
          <div>
            <h2 className="text-sm font-semibold text-[#F5F6F8]">AI Credit Top-up Pricing</h2>
            <p className="mt-0.5 text-xs text-[#7D8594]">
              Platform-wide rate for tenant add-on AI credit purchases. Changes apply immediately to new orders without
              affecting past snapshots.
            </p>
          </div>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={() => void loadPricing()}
            className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-white/[0.03] px-2.5 text-xs text-[#9BA3B2] transition-colors hover:border-white/[0.2] hover:text-[#F5F6F8] cursor-pointer"
          >
            <RefreshCw className="h-3.5 w-3.5" aria-hidden />
            Refresh
          </button>
          {isSuperAdmin && pricing && (
            <button
              type="button"
              onClick={openEditor}
              className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.12] bg-white/[0.05] px-3 text-xs font-medium text-[#F5F6F8] transition-colors hover:border-white/[0.24] hover:bg-white/[0.1] cursor-pointer"
            >
              <Pencil className="h-3.5 w-3.5 text-[#9BA3B2]" aria-hidden />
              Edit pricing
            </button>
          )}
        </div>
      </div>

      {error && (
        <div className="mt-4">
          <Alert type="error" message={error} showIcon />
        </div>
      )}

      {loading && !pricing && (
        <p className="mt-4 text-xs text-[#7D8594]">Loading AI credit pricing…</p>
      )}

      {pricing && (
        <div className="mt-4 grid grid-cols-2 gap-3 sm:grid-cols-4">
          <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] p-3.5">
            <div className="text-[11px] text-[#7D8594]">Unit price (per 1,000 credits)</div>
            <div className="mt-1 text-base font-semibold tabular-nums text-[#F5F6F8]">
              {formatVnd(pricing.unitPricePer1kVnd)}
            </div>
          </div>
          <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] p-3.5">
            <div className="text-[11px] text-[#7D8594]">Purchase range</div>
            <div className="mt-1 text-base font-semibold tabular-nums text-[#F5F6F8]">
              {formatInt(pricing.minCredits)} – {formatInt(pricing.maxCredits)}
            </div>
          </div>
          <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] p-3.5">
            <div className="text-[11px] text-[#7D8594]">Step increment</div>
            <div className="mt-1 text-base font-semibold tabular-nums text-[#F5F6F8]">
              {formatInt(pricing.stepCredits)} credits
            </div>
          </div>
          <div className="rounded-lg border border-white/[0.06] bg-white/[0.02] p-3.5">
            <div className="text-[11px] text-[#7D8594]">Last updated</div>
            <div className="mt-1 text-xs font-medium text-[#E2E7F0]">
              {formatLocalDateTime(pricing.updatedAt)}
            </div>
          </div>
        </div>
      )}

      <Drawer
        title={<span className="text-sm font-semibold text-[#F5F6F8]">Edit AI Credit Top-up Pricing</span>}
        open={drawerOpen}
        onClose={() => !saving && setDrawerOpen(false)}
        width={460}
        footer={
          <div className="flex items-center justify-end gap-2">
            <button
              type="button"
              disabled={saving}
              onClick={() => setDrawerOpen(false)}
              className="rounded-lg border border-white/[0.12] bg-white/[0.04] px-3.5 py-1.5 text-xs font-medium text-[#9BA3B2] hover:text-[#F5F6F8] cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="button"
              disabled={saving}
              onClick={() => void handleSave()}
              className="rounded-lg bg-indigo-600 px-4 py-1.5 text-xs font-semibold text-white hover:bg-indigo-500 disabled:opacity-50 cursor-pointer"
            >
              {saving ? "Saving…" : "Save pricing"}
            </button>
          </div>
        }
      >
        <div className="space-y-5">
          <div className="space-y-1.5">
            <label className="block text-xs font-semibold text-[#F5F6F8]">
              Unit price per 1,000 credits (VND)
            </label>
            <div className="flex items-center gap-2">
              <InputNumber<number>
                min={1000}
                step={5000}
                value={unitPrice}
                formatter={(val) =>
                  val === undefined || val === null ? "" : `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ",")
                }
                parser={(val) => {
                  const cleaned = (val ?? "").replace(/[^\d]/g, "");
                  return cleaned ? Number(cleaned) : (null as unknown as number);
                }}
                style={{ width: "100%" }}
                onChange={(val) => setUnitPrice(val === null || val === undefined ? null : Number(val))}
              />
              <span className="text-xs text-[#7D8594]">₫</span>
            </div>
            {marginPct !== null && (
              <p
                className={`text-[11px] m-0 ${
                  marginPct < 20 ? "text-amber-400" : "text-emerald-400"
                }`}
              >
                Estimated gross margin vs raw API cost (~26.000 ₫ / 1,000 cr):{" "}
                <strong>{marginPct}%</strong>
                {marginPct < 0 ? " (below cost!)" : ""}
              </p>
            )}
          </div>

          <div className="grid grid-cols-1 gap-3 sm:grid-cols-3">
            <div className="space-y-1.5">
              <label className="block text-xs font-medium text-[#E2E7F0]">Min credits</label>
              <InputNumber<number>
                min={1000}
                step={1000}
                value={minCredits}
                style={{ width: "100%" }}
                onChange={(val) => setMinCredits(val === null || val === undefined ? null : Number(val))}
              />
            </div>
            <div className="space-y-1.5">
              <label className="block text-xs font-medium text-[#E2E7F0]">Max credits</label>
              <InputNumber<number>
                min={1000}
                step={10000}
                value={maxCredits}
                style={{ width: "100%" }}
                onChange={(val) => setMaxCredits(val === null || val === undefined ? null : Number(val))}
              />
            </div>
            <div className="space-y-1.5">
              <label className="block text-xs font-medium text-[#E2E7F0]">Step</label>
              <InputNumber<number>
                min={100}
                step={500}
                value={stepCredits}
                style={{ width: "100%" }}
                onChange={(val) => setStepCredits(val === null || val === undefined ? null : Number(val))}
              />
            </div>
          </div>

          <div className="space-y-1.5 border-t border-white/[0.06] pt-4">
            <label className="block text-xs font-semibold text-[#F5F6F8]">
              Reason for change <span className="text-rose-400">*</span>
            </label>
            <p className="text-[11px] text-[#7D8594] m-0">
              Recorded in the platform Admin Audit Log.
            </p>
            <Input.TextArea
              rows={2}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Example: Adjust unit price for USD exchange rate"
            />
          </div>
        </div>
      </Drawer>
    </section>
  );
}

