import { ApiError } from "@/services/api";

export const AI_USAGE_BILLING_URL = "/dashboard/settings?tab=subscription#ai-usage";

export function getAiQuotaError(error: unknown) {
  if (!(error instanceof ApiError)) return null;
  switch (error.code) {
    case "AI_QUOTA_EXCEEDED":
      return { message: "This workspace has used its AI credits for this billing period.", billing: true };
    case "AI_QUOTA_UNAVAILABLE":
      return { message: "AI credits could not be verified. Try again shortly.", billing: false };
    case "RATE_LIMIT_EXCEEDED":
      return { message: "Too many requests. Wait a few seconds and try again.", billing: false };
    default:
      return null;
  }
}
