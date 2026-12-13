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

export const adminPlanService = {
  async listPlans(): Promise<AdminPlanResponse[]> {
    const res = await apiClient.get<AdminApiResponse<AdminPlanResponse[]>>("/admin/plans");
    return res.data.data ?? [];
  },

  async updatePlan(planId: string, payload: UpdateAdminPlanRequest): Promise<AdminPlanResponse> {
    const res = await apiClient.patch<AdminApiResponse<AdminPlanResponse>>(
      `/admin/plans/${encodeURIComponent(planId)}`,
      payload,
    );
    return res.data.data;
  },
};

