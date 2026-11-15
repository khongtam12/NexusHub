import { apiClient, type ApiResponse } from "./api";

export type BillingCycle = "MONTHLY" | "ANNUAL";
export type SubscriptionStatus =
  | "TRIAL"
  | "ACTIVE"
  | "PAST_DUE"
  | "SUSPENDED"
  | "CANCELED"
  | "EXPIRED";

export interface PlanPrice {
  billingCycle: BillingCycle;
  currency: string;
  amountMinor: number;
}

export interface PlanQuota {
  limit: number | null;
  unlimited: boolean;
  unit: string;
}

export interface SubscriptionPlan {
  code: string;
  name: string;
  description: string;
  tierRank: number;
  version: number;
  purchaseReady: boolean;
  prices: PlanPrice[];
  features: Record<string, boolean>;
  quotas: Record<string, PlanQuota>;
}

export interface SubscriptionOverview {
  subscriptionId: string;
  tenantId: string;
  planCode: string;
  planName: string;
  planVersion: number;
  status: SubscriptionStatus;
  billingCycle: BillingCycle | null;
  trialStartedAt: string | null;
  trialEndsAt: string | null;
  trialConsumedAt: string | null;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  cancelAtPeriodEnd: boolean;
  scheduledPlanCode: string | null;
}

export interface SubscriptionChangePreview {
  currentPlanCode: string;
  targetPlanCode: string;
  action:
    | "CONVERT_TRIAL_TO_PAID"
    | "REACTIVATE_SUBSCRIPTION"
    | "RETRY_PAYMENT"
    | "RESUME_SUBSCRIPTION"
    | "CHANGE_BILLING_CYCLE"
    | "RENEW_EARLY"
    | "UPGRADE"
    | "DOWNGRADE"
    | string;
  billingCycle: BillingCycle;
  checkoutRequired: boolean;
  effectiveImmediately: boolean;
  warnings: string[];
}

export interface ScheduledSubscriptionChange {
  id: string;
  targetPlanCode: string;
  targetPlanVersion: number;
  targetBillingCycle: BillingCycle;
  changeType: "DOWNGRADE" | "CHANGE_BILLING_CYCLE";
  status: "SCHEDULED" | "APPLIED" | "CANCELED" | "BLOCKED_BY_USAGE" | "FAILED";
  effectiveAt: string;
  requestedByUserId: string;
  requestedAt: string;
}

export interface ResolvedQuota {
  limit: number | null;
  unlimited: boolean;
}

export interface SubscriptionEntitlements {
  planCode: string;
  planVersion: number;
  features: Record<string, boolean>;
  quotas: Record<string, ResolvedQuota>;
}

export interface SubscriptionSummary {
  overview: SubscriptionOverview;
  scheduledChange: ScheduledSubscriptionChange | null;
  usage: Record<string, number>;
}

class SubscriptionService {
  async listPlans(): Promise<SubscriptionPlan[]> {
    const response = await apiClient.get<ApiResponse<SubscriptionPlan[]>>(
      "/subscription/plans",
    );
    return response.data.data;
  }

  async getOverview(tenantId: string): Promise<SubscriptionOverview> {
    const response = await apiClient.get<ApiResponse<SubscriptionOverview>>(
      `/tenant/${tenantId}/subscription`,
    );
    return response.data.data;
  }

  async getSummary(tenantId: string): Promise<SubscriptionSummary> {
    const response = await apiClient.get<ApiResponse<SubscriptionSummary>>(
      `/tenant/${tenantId}/subscription/summary`,
    );
    return response.data.data;
  }

  async getEntitlements(tenantId: string): Promise<SubscriptionEntitlements> {
    const response = await apiClient.get<ApiResponse<SubscriptionEntitlements>>(
      `/tenant/${tenantId}/subscription/entitlements`,
    );
    return response.data.data;
  }

  async previewChange(
    tenantId: string,
    targetPlanCode: string,
    billingCycle: BillingCycle,
    renewEarly = false,
    applyImmediately = true,
  ): Promise<SubscriptionChangePreview> {
    const response = await apiClient.post<
      ApiResponse<SubscriptionChangePreview>
    >(`/tenant/${tenantId}/subscription/change-preview`, {
      targetPlanCode,
      billingCycle,
      renewEarly,
      applyImmediately,
    });
    return response.data.data;
  }

  async getScheduledChange(
    tenantId: string,
  ): Promise<ScheduledSubscriptionChange | null> {
    const response = await apiClient.get<
      ApiResponse<ScheduledSubscriptionChange | null>
    >(`/tenant/${tenantId}/subscription/changes/current`);
    return response.data.data ?? null;
  }

  async simulateCheckout(
    tenantId: string,
    targetPlanCode: string,
    billingCycle: BillingCycle,
    renewEarly = false,
    applyImmediately = true,
  ): Promise<SubscriptionOverview> {
    const response = await apiClient.post<ApiResponse<SubscriptionOverview>>(
      `/tenant/${tenantId}/subscription/simulate-checkout`,
      { targetPlanCode, billingCycle, renewEarly, applyImmediately },
    );
    return response.data.data;
  }
}

export const subscriptionService = new SubscriptionService();
