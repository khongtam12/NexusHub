import { apiClient } from "./api";

export interface AiCreditTopupConfig {
  unitPricePer1kVnd: number;
  minCredits: number;
  maxCredits: number;
  stepCredits: number;
  presets: number[];
  currency: string;
  currentPeriodStart: string | null;
  currentPeriodEnd: string | null;
  eligibleToPurchase: boolean;
  ineligibleReason: string | null;
  paymentProvider: string;
  mockConfirmEnabled: boolean;
}

export type TopupOrderStatus = "PENDING" | "PAID" | "EXPIRED" | "CANCELED" | "MANUAL_REVIEW";

export interface AiCreditTopupOrder {
  id: string;
  orderNumber: string;
  tenantId: string;
  creditsAmount: number;
  unitPricePer1kVndSnapshot: number;
  amountVnd: number;
  currency: string;
  billingPeriodStart: string;
  grantExpiresAtSnapshot: string;
  status: TopupOrderStatus;
  paymentProvider: string;
  providerPaymentRef: string | null;
  checkoutUrl: string | null;
  qrUrl: string | null;
  paymentContent: string | null;
  bankPublicId: string | null;
  providerSandbox: boolean;
  paymentExpiresAt: string;
  paidAt: string | null;
  canceledAt: string | null;
  reviewReason: string | null;
  createdAt: string;
}

interface ApiEnvelope<T> {
  status: number;
  message: string;
  data: T;
}

export const tenantAiTopupService = {
  async getConfig(tenantId: string, signal?: AbortSignal) {
    const { data } = await apiClient.get<ApiEnvelope<AiCreditTopupConfig>>(
      `/tenant/${tenantId}/ai-credits/topup-config`,
      { signal },
    );
    return data.data;
  },

  async createOrder(tenantId: string, creditsAmount: number, idempotencyKey: string) {
    const { data } = await apiClient.post<ApiEnvelope<AiCreditTopupOrder>>(
      `/tenant/${tenantId}/ai-credits/topup-orders`,
      { creditsAmount, idempotencyKey },
    );
    return data.data;
  },

  async getOrder(tenantId: string, orderId: string, signal?: AbortSignal) {
    const { data } = await apiClient.get<ApiEnvelope<AiCreditTopupOrder>>(
      `/tenant/${tenantId}/ai-credits/topup-orders/${orderId}`,
      { signal },
    );
    return data.data;
  },

  async listOrders(tenantId: string, signal?: AbortSignal) {
    const { data } = await apiClient.get<ApiEnvelope<AiCreditTopupOrder[]>>(
      `/tenant/${tenantId}/ai-credits/topup-orders`,
      { signal },
    );
    return data.data ?? [];
  },

  async mockPayOrder(tenantId: string, orderId: string) {
    const { data } = await apiClient.post<ApiEnvelope<AiCreditTopupOrder>>(
      `/tenant/${tenantId}/ai-credits/topup-orders/${orderId}/mock-pay`,
    );
    return data.data;
  },
};

