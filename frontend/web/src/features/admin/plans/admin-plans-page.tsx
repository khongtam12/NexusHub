"use client";

import { useCallback, useEffect, useMemo, useState } from "react";
import { Alert, Drawer, Input, InputNumber, Spin, Switch } from "antd";
import {
  Check,
  ChevronDown,
  ChevronUp,
  Lock,
  Minus,
  Pencil,
  RefreshCw,
  Search,
} from "lucide-react";
import { toast } from "@/components/ui/toast";
import {
  adminPlanService,
  type AdminPlanResponse,
  type BillingCycle,
  type UpdateAdminPlanRequest,
} from "@/services/admin-plan.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { AdminAiCreditPricingCard } from "./admin-ai-credit-pricing-card";

interface EditablePrice {
  billingCycle: BillingCycle;
  currency: string;
  amountMinor: number | null;
  discountPercent: number | null;
  taxPercent: number | null;
  active: boolean;
}

interface EditableQuota {
  quotaKey: string;
  displayName: string;
  unit: string;
  limitValue: number | null;
  unlimited: boolean;
}

interface EditableFeature {
  featureKey: string;
  displayName: string;
  owningService: string;
  enabled: boolean;
  locked: boolean;
}

const QUOTA_LABELS: Record<string, { label: string; unit: string }> = {
  MAX_AGENTS: { label: "Active agents", unit: "agents" },
  MAX_CHANNELS: { label: "Connected channels", unit: "channels" },
  MAX_TEAM_INBOXES: { label: "Team inboxes", unit: "inboxes" },
  MAX_BRANDS: { label: "Brands", unit: "brands" },
  MAX_KB_SIZE_MB: { label: "Knowledge storage", unit: "MB" },
};

function formatVnd(amount: number): string {
  return new Intl.NumberFormat("vi-VN").format(amount) + " ₫";
}

function roundHalfUpPercent(amount: number, percent: number): number {
  const bps = Math.round(percent * 100);
  return Number((BigInt(amount) * BigInt(bps) + BigInt(5000)) / BigInt(10000));
}

function previewPriceBreakdown(
  amountMinor: number | null,
  discountPercent: number | null,
  taxPercent: number | null,
) {
  const subtotal = Math.max(0, Math.round(amountMinor ?? 0));
  const d = Math.min(99.99, Math.max(0, Number(discountPercent ?? 0)));
  const t = Math.min(100, Math.max(0, Number(taxPercent ?? 0)));
  const discount = roundHalfUpPercent(subtotal, d);
  const taxable = subtotal - discount;
  const tax = roundHalfUpPercent(taxable, t);
  return { subtotal, discount, tax, total: taxable + tax };
}

function formatQuotaValue(
  limitValue: number | null,
  unlimited: boolean,
  quotaKey: string,
  fallbackUnit: string,
): string {
  if (unlimited) return "Unlimited";
  const formatted = new Intl.NumberFormat("vi-VN").format(limitValue ?? 0);
  const unit = QUOTA_LABELS[quotaKey]?.unit ?? fallbackUnit.toLowerCase();
  return `${formatted} ${unit}`;
}

export function AdminPlansPage() {
  const { isSuperAdmin } = useAdminRole();
  const [plans, setPlans] = useState<AdminPlanResponse[]>([]);
  const [loading, setLoading] = useState(true);
  const [loadError, setLoadError] = useState<string | null>(null);
  const [expandedCards, setExpandedCards] = useState<Record<string, boolean>>({});

  const [editingPlan, setEditingPlan] = useState<AdminPlanResponse | null>(null);
  const [name, setName] = useState("");
  const [description, setDescription] = useState("");
  const [active, setActive] = useState(true);
  const [prices, setPrices] = useState<EditablePrice[]>([]);
  const [quotas, setQuotas] = useState<EditableQuota[]>([]);
  const [features, setFeatures] = useState<EditableFeature[]>([]);
  const [featureSearch, setFeatureSearch] = useState("");
  const [reason, setReason] = useState("");
  const [saving, setSaving] = useState(false);

  const fetchPlans = useCallback(async () => {
    setLoading(true);
    setLoadError(null);
    try {
      const data = await adminPlanService.listPlans();
      setPlans(data);
    } catch (err: unknown) {
      setLoadError(err instanceof Error ? err.message : "Couldn't load subscription plans.");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    adminPlanService
      .listPlans()
      .then((data) => {
        if (!cancelled) {
          setPlans(data);
          setLoadError(null);
        }
      })
      .catch((err: unknown) => {
        if (!cancelled) {
          setLoadError(err instanceof Error ? err.message : "Couldn't load subscription plans.");
        }
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, []);

  const totalActiveTenants = useMemo(
    () => plans.reduce((sum, p) => sum + (p.activeTenantCount ?? 0), 0),
    [plans],
  );

  const filteredFeatures = useMemo(() => {
    const q = featureSearch.trim().toLowerCase();
    if (!q) return features;
    return features.filter(
      (f) =>
        f.displayName.toLowerCase().includes(q) ||
        f.featureKey.toLowerCase().includes(q) ||
        f.owningService.toLowerCase().includes(q),
    );
  }, [features, featureSearch]);

  const openEditor = (plan: AdminPlanResponse) => {
    setEditingPlan(plan);
    setName(plan.name);
    setDescription(plan.description ?? "");
    setActive(plan.active);

    const monthly = plan.prices.find((p) => p.billingCycle === "MONTHLY" && p.currency === "VND");
    const yearly = plan.prices.find((p) => p.billingCycle === "ANNUAL" && p.currency === "VND");
    setPrices([
      {
        billingCycle: "MONTHLY",
        currency: "VND",
        amountMinor: monthly?.amountMinor ?? 0,
        discountPercent: Number(monthly?.discountPercent ?? 0),
        taxPercent: Number(monthly?.taxPercent ?? 0),
        active: monthly ? monthly.active : true,
      },
      {
        billingCycle: "ANNUAL",
        currency: "VND",
        amountMinor: yearly?.amountMinor ?? 0,
        discountPercent: Number(yearly?.discountPercent ?? 0),
        taxPercent: Number(yearly?.taxPercent ?? 0),
        active: yearly ? yearly.active : false,
      },
    ]);

    setQuotas(
      plan.quotas.map((q) => ({
        quotaKey: q.quotaKey,
        displayName: QUOTA_LABELS[q.quotaKey]?.label ?? q.displayName,
        unit: QUOTA_LABELS[q.quotaKey]?.unit ?? q.unit,
        limitValue: q.limitValue ?? 0,
        unlimited: q.unlimited,
      })),
    );

    setFeatures(
      [...plan.features]
        .sort((a, b) => Number(b.locked) - Number(a.locked) || Number(b.enabled) - Number(a.enabled))
        .map((f) => ({
          featureKey: f.featureKey,
          displayName: f.displayName,
          owningService: f.owningService,
          enabled: f.enabled,
          locked: f.locked,
        })),
    );

    setFeatureSearch("");
    setReason("");
  };

  const handleSave = async () => {
    if (!editingPlan) return;
    if (!name.trim()) {
      toast.error("Enter a plan name.");
      return;
    }
    if (!reason.trim()) {
      toast.error("Enter a reason for the change so it can be saved to the admin log.");
      return;
    }

    const payload: UpdateAdminPlanRequest = {
      name: name.trim(),
      description: description.trim(),
      active,
      prices: prices.map((p) => ({
        billingCycle: p.billingCycle,
        currency: p.currency,
        amountMinor: Math.max(0, Math.round(p.amountMinor ?? 0)),
        discountPercent: Math.round(Math.min(99.99, Math.max(0, Number(p.discountPercent ?? 0))) * 100) / 100,
        taxPercent: Math.round(Math.min(100, Math.max(0, Number(p.taxPercent ?? 0))) * 100) / 100,
        active: p.active,
      })),
      quotas: quotas.map((q) => ({
        quotaKey: q.quotaKey,
        limitValue: q.unlimited ? null : Math.max(0, Math.round(q.limitValue ?? 0)),
        unlimited: q.unlimited,
      })),
      features: features.map((f) => ({
        featureKey: f.featureKey,
        enabled: f.locked ? true : f.enabled,
      })),
      reason: reason.trim(),
    };

    setSaving(true);
    try {
      const updated = await adminPlanService.updatePlan(editingPlan.id, payload);
      setPlans((prev) => prev.map((p) => (p.id === updated.id ? updated : p)));
      toast.success(`Plan ${updated.name} updated.`);
      setEditingPlan(null);
    } catch (err: unknown) {
      const msg = err instanceof Error ? err.message : "";
      const isGenericTechnical =
        !msg ||
        msg.includes("An unexpected error occurred") ||
        msg.includes("Reference:") ||
        msg.includes("Request failed");
      toast.error(isGenericTechnical ? "Couldn't save changes right now. Please try again later." : msg);
    } finally {
      setSaving(false);
    }
  };

  return (
    <div className="space-y-5 pb-8">
      {/* Clean Page Header */}
      <div className="flex flex-wrap items-end justify-between gap-4 border-b border-white/[0.07] pb-4">
        <div>
          <h1 className="text-lg font-semibold tracking-tight text-[#F5F6F8] m-0">
            Subscription plans
          </h1>
          <p className="mt-1 text-xs text-[#8B93A1] m-0">
            Manage pricing, resource limits and feature access for the 3 system plans ·{" "}
            <span className="text-[#D1D7E0] font-medium tabular-nums">{totalActiveTenants}</span>{" "}
            active workspaces
          </p>
        </div>

        <button
          type="button"
          onClick={() => void fetchPlans()}
          disabled={loading}
          className="inline-flex h-8.5 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-transparent px-3 text-xs font-medium text-[#C8CFD9] transition-colors hover:border-white/[0.2] hover:bg-white/[0.04] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
        >
          <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
          <span>Refresh</span>
        </button>
      </div>

      {loadError && <Alert type="error" showIcon title={loadError} />}

      {/* 3 Plan Columns — Flat, Crisp, High-Craft Dark Surface */}
      {loading && plans.length === 0 ? (
        <div className="flex justify-center py-20">
          <Spin size="large" />
        </div>
      ) : (
        <div className="grid grid-cols-1 gap-4 lg:grid-cols-3">
          {plans.map((plan) => {
            const monthly = plan.prices.find((p) => p.billingCycle === "MONTHLY" && p.active);
            const yearly = plan.prices.find((p) => p.billingCycle === "ANNUAL" && p.active);
            const sortedFeatures = [...plan.features].sort(
              (a, b) => Number(b.enabled) - Number(a.enabled) || a.displayName.localeCompare(b.displayName),
            );
            const enabledCount = sortedFeatures.filter((f) => f.enabled).length;
            const isExpanded = !!expandedCards[plan.id];
            const visibleFeatures = isExpanded ? sortedFeatures : sortedFeatures.slice(0, 7);

            return (
              <div
                key={plan.id}
                className="flex flex-col rounded-xl border border-white/[0.08] bg-[#111318] transition-colors hover:border-white/[0.14]"
              >
                {/* Header */}
                <div className="p-5 pb-4">
                  <div className="flex items-start justify-between gap-2">
                    <div className="flex items-center gap-2">
                      <h2 className="text-[15px] font-semibold text-[#F5F6F8] m-0">{plan.name}</h2>
                      <span className="rounded border border-white/[0.1] bg-white/[0.03] px-1.5 py-0.5 font-mono text-[10px] text-[#9BA3B2]">
                        {plan.code}
                      </span>
                    </div>
                    <span className="inline-flex items-center gap-1.5 text-[11px] font-medium text-[#9BA3B2]">
                      <span
                        className={`h-1.5 w-1.5 rounded-full ${
                          plan.active ? "bg-emerald-400" : "bg-[#6B7280]"
                        }`}
                      />
                      {plan.active ? "On sale" : "Hidden"}
                    </span>
                  </div>
                  <p className="mt-1.5 min-h-[34px] text-xs leading-relaxed text-[#8B93A1] m-0">
                    {plan.description || "No description"}
                  </p>
                </div>

                {/* Price + Usage Strip */}
                <div className="border-y border-white/[0.06] bg-white/[0.015] px-5 py-3.5">
                  <div className="flex items-baseline justify-between gap-2">
                    <div>
                      <span className="text-xl font-semibold tracking-tight text-[#F5F6F8] tabular-nums">
                        {monthly ? formatVnd(monthly.totalMinor ?? monthly.amountMinor) : "—"}
                      </span>
                      <span className="ml-1 text-xs text-[#7D8594]">/ month</span>
                      {monthly && (Number(monthly.discountPercent) > 0 || Number(monthly.taxPercent) > 0) && (
                        <div className="mt-1 flex flex-wrap items-center gap-1.5 text-[10px]">
                          {Number(monthly.discountPercent) > 0 && (
                            <span className="rounded border border-emerald-500/25 bg-emerald-500/10 px-1.5 py-0.5 font-medium text-emerald-300">
                              -{Number(monthly.discountPercent)}%
                            </span>
                          )}
                          {Number(monthly.taxPercent) > 0 && (
                            <span className="rounded border border-sky-500/25 bg-sky-500/10 px-1.5 py-0.5 font-medium text-sky-300">
                              +{Number(monthly.taxPercent)}% VAT
                            </span>
                          )}
                        </div>
                      )}
                    </div>
                    <div className="text-right text-xs text-[#8B93A1] tabular-nums">
                      Yearly:{" "}
                      <span className="font-medium text-[#D1D7E0]">
                        {yearly ? formatVnd(yearly.totalMinor ?? yearly.amountMinor) : "Not enabled"}
                      </span>
                      {yearly && (Number(yearly.discountPercent) > 0 || Number(yearly.taxPercent) > 0) && (
                        <div className="mt-1 flex flex-wrap justify-end gap-1.5 text-[10px]">
                          {Number(yearly.discountPercent) > 0 && (
                            <span className="rounded border border-emerald-500/25 bg-emerald-500/10 px-1.5 py-0.5 font-medium text-emerald-300">
                              -{Number(yearly.discountPercent)}%
                            </span>
                          )}
                          {Number(yearly.taxPercent) > 0 && (
                            <span className="rounded border border-sky-500/25 bg-sky-500/10 px-1.5 py-0.5 font-medium text-sky-300">
                              +{Number(yearly.taxPercent)}% VAT
                            </span>
                          )}
                        </div>
                      )}
                    </div>
                  </div>
                  <div className="mt-2 flex items-center justify-between text-xs text-[#8B93A1]">
                    <span>Workspaces on this plan</span>
                    <span className="font-medium text-[#E2E7F0] tabular-nums">
                      {plan.activeTenantCount}
                    </span>
                  </div>
                </div>

                {/* Quotas */}
                <div className="border-b border-white/[0.06] px-5 py-4">
                  <div className="mb-2.5 text-[11px] font-medium text-[#7D8594]">
                    Resource limits
                  </div>
                  <div className="space-y-2">
                    {plan.quotas.map((q) => (
                      <div key={q.quotaKey} className="flex items-center justify-between text-xs">
                        <span className="text-[#9BA3B2]">
                          {QUOTA_LABELS[q.quotaKey]?.label ?? q.displayName}
                        </span>
                        <span className="font-medium text-[#F5F6F8] tabular-nums">
                          {formatQuotaValue(q.limitValue, q.unlimited, q.quotaKey, q.unit)}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>

                {/* Features */}
                <div className="flex-1 px-5 py-4">
                  <div className="mb-2.5 flex items-center justify-between">
                    <span className="text-[11px] font-medium text-[#7D8594]">Features</span>
                    <span className="text-[11px] font-medium text-[#9BA3B2] tabular-nums">
                      {enabledCount}/{sortedFeatures.length}
                    </span>
                  </div>
                  <div className="space-y-1.5">
                    {visibleFeatures.map((f) => (
                      <div key={f.featureKey} className="flex items-center justify-between gap-2 text-xs">
                        <span
                          className={`truncate ${
                            f.enabled ? "text-[#D1D7E0]" : "text-[#586070]"
                          }`}
                        >
                          {f.displayName}
                        </span>
                        {f.enabled ? (
                          <Check className="h-3.5 w-3.5 shrink-0 text-emerald-400" />
                        ) : (
                          <Minus className="h-3.5 w-3.5 shrink-0 text-[#454D5B]" />
                        )}
                      </div>
                    ))}
                  </div>

                  {sortedFeatures.length > 7 && (
                    <button
                      type="button"
                      onClick={() =>
                        setExpandedCards((prev) => ({ ...prev, [plan.id]: !prev[plan.id] }))
                      }
                      className="mt-3 inline-flex items-center gap-1 text-xs font-medium text-[#9BA3B2] transition-colors hover:text-[#F5F6F8] cursor-pointer"
                    >
                      {isExpanded ? (
                        <>
                          <ChevronUp className="h-3.5 w-3.5" />
                          <span>Show less</span>
                        </>
                      ) : (
                        <>
                          <ChevronDown className="h-3.5 w-3.5" />
                          <span>Show {sortedFeatures.length - 7} more features</span>
                        </>
                      )}
                    </button>
                  )}
                </div>

                {/* Footer Action */}
                {isSuperAdmin && (
                  <div className="border-t border-white/[0.06] px-5 py-3.5">
                    <button
                      type="button"
                      onClick={() => openEditor(plan)}
                      className="flex h-8.5 w-full items-center justify-center gap-1.5 rounded-lg border border-white/[0.12] bg-white/[0.04] px-3 text-xs font-medium text-[#F5F6F8] transition-colors hover:border-white/[0.22] hover:bg-white/[0.08] cursor-pointer"
                    >
                      <Pencil className="h-3.5 w-3.5 text-[#9BA3B2]" />
                      <span>Edit configuration</span>
                    </button>
                  </div>
                )}
              </div>
            );
          })}
        </div>
      )}

      <AdminAiCreditPricingCard isSuperAdmin={isSuperAdmin} />

      {/* Clean Slide-over Drawer */}
      <Drawer
        title={
          editingPlan ? (
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold text-[#F5F6F8]">
                Edit plan {editingPlan.name}
              </span>
              <span className="rounded border border-white/[0.1] bg-white/[0.04] px-1.5 py-0.5 font-mono text-[10px] text-[#9BA3B2]">
                {editingPlan.code}
              </span>
            </div>
          ) : (
            "Edit plan"
          )
        }
        open={editingPlan !== null}
        onClose={() => !saving && setEditingPlan(null)}
        size="large"
        styles={{ body: { paddingBottom: 24 } }}
        footer={
          <div className="flex items-center justify-end gap-2 py-1">
            <button
              type="button"
              onClick={() => setEditingPlan(null)}
              disabled={saving}
              className="inline-flex h-8.5 items-center justify-center rounded-lg border border-white/[0.12] bg-transparent px-4 text-xs font-medium text-[#C8CFD9] transition-colors hover:bg-white/[0.05] hover:text-[#F5F6F8] disabled:opacity-50 cursor-pointer"
            >
              Cancel
            </button>
            <button
              type="button"
              onClick={() => void handleSave()}
              disabled={saving}
              className="inline-flex h-8.5 items-center justify-center rounded-lg bg-[#F5F6F8] px-4 text-xs font-semibold text-[#0B0D12] transition-colors hover:bg-white disabled:opacity-50 cursor-pointer"
            >
              {saving ? "Saving..." : "Save changes"}
            </button>
          </div>
        }
      >
        <div className="divide-y divide-white/[0.07]">
          {/* 1. Basic Info */}
          <section className="space-y-3 pb-5">
            <div className="text-xs font-semibold text-[#F5F6F8]">General</div>
            <div>
              <label className="mb-1.5 block text-xs text-[#9BA3B2]">Display name</label>
              <Input value={name} onChange={(e) => setName(e.target.value)} maxLength={100} />
            </div>
            <div>
              <label className="mb-1.5 block text-xs text-[#9BA3B2]">Short description</label>
              <Input.TextArea
                rows={2}
                value={description}
                onChange={(e) => setDescription(e.target.value)}
                maxLength={1000}
              />
            </div>
            <div className="flex items-center justify-between gap-4 pt-1">
              <div>
                <div className="text-xs font-medium text-[#E2E7F0]">Show on pricing page</div>
                <div className="text-[11px] text-[#7D8594]">
                  Hides it from new sign-ups; workspaces already on it are not affected
                </div>
              </div>
              <Switch checked={active} onChange={setActive} />
            </div>
          </section>

          {/* 2. Pricing */}
          <section className="space-y-3 py-5">
            <div>
              <div className="text-xs font-semibold text-[#F5F6F8]">Plan price (VND, tax-exclusive)</div>
              <div className="mt-0.5 text-[11px] text-[#7D8594]">
                Total = (Base price − Discount) + VAT. Existing paid orders keep their original snapshot.
              </div>
            </div>
            <div className="space-y-3">
              {prices.map((price, idx) => {
                const preview = previewPriceBreakdown(
                  price.amountMinor,
                  price.discountPercent,
                  price.taxPercent,
                );
                const invalidZeroTotal = price.active && preview.total <= 0;
                return (
                  <div
                    key={price.billingCycle}
                    className="space-y-3 rounded-lg border border-white/[0.07] bg-white/[0.02] px-3.5 py-3"
                  >
                    <div className="flex flex-wrap items-center justify-between gap-3">
                      <div className="flex items-center gap-3">
                        <Switch
                          size="small"
                          checked={price.active}
                          onChange={(checked) =>
                            setPrices((prev) =>
                              prev.map((item, i) => (i === idx ? { ...item, active: checked } : item)),
                            )
                          }
                        />
                        <div>
                          <div className="text-xs font-medium text-[#E2E7F0]">
                            {price.billingCycle === "MONTHLY" ? "Monthly" : "Yearly"}
                          </div>
                          <div className="text-[11px] text-[#7D8594]">
                            {price.active ? "Active" : "Not enabled"}
                          </div>
                        </div>
                      </div>
                      <div className="flex items-center gap-2">
                        <InputNumber<number>
                          min={0}
                          step={10000}
                          disabled={!price.active}
                          value={price.amountMinor}
                          formatter={(val) =>
                            val === undefined || val === null
                              ? ""
                              : `${val}`.replace(/\B(?=(\d{3})+(?!\d))/g, ",")
                          }
                          parser={(val) => {
                            const cleaned = (val ?? "").replace(/[^\d]/g, "");
                            return cleaned ? Number(cleaned) : (null as unknown as number);
                          }}
                          style={{ width: 165 }}
                          onChange={(val) =>
                            setPrices((prev) =>
                              prev.map((item, i) =>
                                i === idx
                                  ? { ...item, amountMinor: val === null || val === undefined ? null : Number(val) }
                                  : item,
                              ),
                            )
                          }
                        />
                        <span className="text-xs text-[#7D8594]">₫</span>
                      </div>
                    </div>

                    <div className="grid grid-cols-1 gap-3 border-t border-white/[0.06] pt-2.5 sm:grid-cols-2">
                      <div className="flex items-center justify-between gap-2">
                        <label className="text-[11px] text-[#9BA3B2]">Discount (%)</label>
                        <InputNumber<number>
                          min={0}
                          max={99.99}
                          step={1}
                          precision={2}
                          disabled={!price.active}
                          value={price.discountPercent}
                          style={{ width: 110 }}
                          onChange={(val) =>
                            setPrices((prev) =>
                              prev.map((item, i) =>
                                i === idx
                                  ? { ...item, discountPercent: val === null || val === undefined ? 0 : Number(val) }
                                  : item,
                              ),
                            )
                          }
                        />
                      </div>
                      <div className="flex items-center justify-between gap-2">
                        <label className="text-[11px] text-[#9BA3B2]">Tax / VAT (%)</label>
                        <InputNumber<number>
                          min={0}
                          max={100}
                          step={1}
                          precision={2}
                          disabled={!price.active}
                          value={price.taxPercent}
                          style={{ width: 110 }}
                          onChange={(val) =>
                            setPrices((prev) =>
                              prev.map((item, i) =>
                                i === idx
                                  ? { ...item, taxPercent: val === null || val === undefined ? 0 : Number(val) }
                                  : item,
                              ),
                            )
                          }
                        />
                      </div>
                    </div>

                    {price.active && (
                      <div className="flex flex-wrap items-center justify-between gap-2 rounded-md border border-white/[0.05] bg-black/20 px-3 py-2 text-[11px] text-[#9BA3B2] tabular-nums">
                        <span>
                          Base {formatVnd(preview.subtotal)}
                          {preview.discount > 0 ? ` − ${formatVnd(preview.discount)}` : ""}
                          {preview.tax > 0 ? ` + ${formatVnd(preview.tax)} VAT` : ""}
                        </span>
                        <span className={invalidZeroTotal ? "font-semibold text-rose-400" : "font-semibold text-[#F5F6F8]"}>
                          Total: {formatVnd(preview.total)}
                        </span>
                      </div>
                    )}
                  </div>
                );
              })}
            </div>
          </section>

          {/* 3. Quotas */}
          <section className="space-y-3 py-5">
            <div className="text-xs font-semibold text-[#F5F6F8]">Resource limits</div>
            <div className="space-y-2">
              {quotas.map((q, idx) => (
                <div
                  key={q.quotaKey}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-white/[0.06] bg-white/[0.015] px-3.5 py-2"
                >
                  <div>
                    <div className="text-xs font-medium text-[#E2E7F0]">{q.displayName}</div>
                    <div className="font-mono text-[10px] text-[#6E7685]">{q.quotaKey}</div>
                  </div>
                  <div className="flex items-center gap-3">
                    <InputNumber<number>
                      min={0}
                      disabled={q.unlimited}
                      value={q.unlimited ? null : q.limitValue}
                      placeholder="Unlimited"
                      style={{ width: 120 }}
                      onChange={(val) =>
                        setQuotas((prev) =>
                          prev.map((item, i) =>
                            i === idx
                              ? { ...item, limitValue: val === null || val === undefined ? null : Number(val) }
                              : item,
                          ),
                        )
                      }
                    />
                    <label className="inline-flex items-center gap-1.5 text-[11px] text-[#8B93A1] cursor-pointer select-none">
                      <Switch
                        size="small"
                        checked={q.unlimited}
                        onChange={(checked) =>
                          setQuotas((prev) =>
                            prev.map((item, i) => (i === idx ? { ...item, unlimited: checked } : item)),
                          )
                        }
                      />
                      <span>Unlimited</span>
                    </label>
                  </div>
                </div>
              ))}
            </div>
          </section>

          {/* 4. Features */}
          <section className="space-y-3 py-5">
            <div className="flex items-center justify-between">
              <div className="text-xs font-semibold text-[#F5F6F8]">Included features</div>
              <span className="text-xs text-[#8B93A1] tabular-nums">
                {features.filter((f) => f.enabled).length}/{features.length} enabled
              </span>
            </div>

            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#6E7685]" />
              <Input
                value={featureSearch}
                onChange={(e) => setFeatureSearch(e.target.value)}
                placeholder="Filter features..."
                style={{ paddingLeft: 32 }}
              />
            </div>

            <div className="max-h-64 divide-y divide-white/[0.05] overflow-y-auto rounded-lg border border-white/[0.07]">
              {filteredFeatures.map((f) => (
                <div
                  key={f.featureKey}
                  className="flex items-center justify-between gap-3 px-3.5 py-2"
                >
                  <div className="min-w-0">
                    <div className="flex items-center gap-1.5">
                      <span className="truncate text-xs font-medium text-[#E2E7F0]">
                        {f.displayName}
                      </span>
                      {f.locked && (
                        <span className="inline-flex items-center gap-0.5 text-[10px] text-[#7D8594]">
                          <Lock className="h-2.5 w-2.5" />
                          Core
                        </span>
                      )}
                    </div>
                    <div className="font-mono text-[10px] text-[#6E7685]">
                      {f.featureKey} · {f.owningService}
                    </div>
                  </div>
                  <Switch
                    size="small"
                    checked={f.enabled}
                    disabled={f.locked}
                    onChange={(checked) =>
                      setFeatures((prev) =>
                        prev.map((item) =>
                          item.featureKey === f.featureKey ? { ...item, enabled: checked } : item,
                        ),
                      )
                    }
                  />
                </div>
              ))}
            </div>
          </section>

          {/* 5. Audit Reason */}
          <section className="space-y-1.5 pt-5">
            <label className="block text-xs font-semibold text-[#F5F6F8]">
              Reason for change <span className="text-rose-400">*</span>
            </label>
            <p className="text-[11px] text-[#7D8594] m-0">
              Saved with the actor in the admin log (Audit Log).
            </p>
            <Input.TextArea
              rows={2}
              value={reason}
              onChange={(e) => setReason(e.target.value)}
              placeholder="Example: Adjust the Essential monthly price and raise the agent limit"
            />
          </section>
        </div>
      </Drawer>
    </div>
  );
}
