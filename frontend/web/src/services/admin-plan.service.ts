import { apiClient } from "./api";

interface AdminApiResponse<T> {
  status: number;
  message: string;
  data: T;
}

export type BillingCycle = "MONTHLY" | "ANNUAL";

export interface AdminPlanPriceItem {
  id: string | null;
  billingCycle: BillingCycle;
  currency: string;
  amountMinor: number;
  discountPercent: number;
  taxPercent: number;
  discountMinor: number;
  taxMinor: number;
  totalMinor: number;
  active: boolean;
}

export interface AdminPlanQuotaItem {
  quotaKey: string;
  displayName: string;
  unit: string;
  owningService: string;
  limitValue: number | null;
  unlimited: boolean;
}

export interface AdminPlanFeatureItem {
  featureKey: string;
  displayName: string;
  owningService: string;
  enabled: boolean;
  locked: boolean;
}

export interface AdminPlanResponse {
  id: string;
  code: string;
  name: string;
  description: string | null;
  tierRank: number;
  active: boolean;
  versionId: string;
  versionNumber: number;
  effectiveFrom: string | null;
  activeTenantCount: number;
  prices: AdminPlanPriceItem[];
  quotas: AdminPlanQuotaItem[];
  features: AdminPlanFeatureItem[];
}

export interface UpdateAdminPlanRequest {
  name: string;
  description: string;
  active: boolean;
  prices: {
    billingCycle: BillingCycle;
    currency: string;
    amountMinor: number;
    discountPercent: number;
    taxPercent: number;
    active: boolean;
  }[];
  quotas: {
    quotaKey: string;
    limitValue: number | null;
    unlimited: boolean;
  }[];
  features: {
    featureKey: string;
    enabled: boolean;
  }[];
  reason: string;
}

export interface AdminRevenueMonthlyPoint {
  month: string;
  orderValueMinor: number;
  subtotalMinor: number;
  discountMinor: number;
  taxMinor: number;
  orderCount: number;
}

export interface AdminRevenuePlanBreakdown {
  planCode: string;
  planName: string;
  orderValueMinor: number;
  orderCount: number;
  sharePercent: number;
}

export interface AdminRevenueCycleBreakdown {
  billingCycle: BillingCycle;
  orderValueMinor: number;
  orderCount: number;
}

export interface AdminRevenueStatsResponse {
  currency: string;
  months: number;
  timezone: string;
  includeSandbox: boolean;
  totalOrderValueMinor: number;
  totalSubtotalMinor: number;
  totalDiscountMinor: number;
  totalTaxMinor: number;
  paidOrderCount: number;
  currentMonthToDateMinor: number;
  previousMonthFullMinor: number;
  monthOverMonthChangePct: number | null;
  activePendingPaymentCount: number;
  paidProcessingCount: number;
  paidProcessingAmountMinor: number;
  unfulfilledPaidReviewCount: number;
  unfulfilledPaidReviewAmountMinor: number;
  recordedRefundOrderCount: number;
  monthlySeries: AdminRevenueMonthlyPoint[];
  byPlan: AdminRevenuePlanBreakdown[];
  byBillingCycle: AdminRevenueCycleBreakdown[];
}

export interface AdminAiCreditTopupPricingResponse {
  unitPricePer1kVnd: number;
  minCredits: number;
  maxCredits: number;
  stepCredits: number;
  currency: string;
  updatedByUserId: string | null;
  updatedAt: string;
}

export interface UpdateAdminAiCreditTopupPricingRequest {
  unitPricePer1kVnd: number;
  minCredits: number;
  maxCredits: number;
  stepCredits: number;
  reason: string;
}

export const adminPlanService = {
  async listPlans(): Promise<AdminPlanResponse[]> {
    const res = await apiClient.get<AdminApiResponse<AdminPlanResponse[]>>("/admin/plans");
    return res.data.data ?? [];
  },

  async getRevenueStats(
    months = 6,
    currency = "VND",
    includeSandbox = false,
  ): Promise<AdminRevenueStatsResponse> {
    const res = await apiClient.get<AdminApiResponse<AdminRevenueStatsResponse>>(
      "/admin/plans/revenue-stats",
      { params: { months, currency, includeSandbox } },
    );
    return res.data.data;
  },

  async updatePlan(planId: string, payload: UpdateAdminPlanRequest): Promise<AdminPlanResponse> {
    const res = await apiClient.patch<AdminApiResponse<AdminPlanResponse>>(
      `/admin/plans/${encodeURIComponent(planId)}`,
      payload,
    );
    return res.data.data;
  },

  async getAiTopupPricing(): Promise<AdminAiCreditTopupPricingResponse> {
    const res = await apiClient.get<AdminApiResponse<AdminAiCreditTopupPricingResponse>>(
      "/admin/ai-credits/topup-pricing",
    );
    return res.data.data;
  },

  async updateAiTopupPricing(
    payload: UpdateAdminAiCreditTopupPricingRequest,
  ): Promise<AdminAiCreditTopupPricingResponse> {
    const res = await apiClient.put<AdminApiResponse<AdminAiCreditTopupPricingResponse>>(
      "/admin/ai-credits/topup-pricing",
      payload,
    );
    return res.data.data;
  },
};

