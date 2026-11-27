import { ApiError } from "@/services/api";

export interface ActionErrorFeedback {
  message: string;
  planLimitReached: boolean;
  temporarilyUnavailable: boolean;
}

function responseStatus(error: ApiError): number | undefined {
  if (!error.data || typeof error.data !== "object" || !("status" in error.data)) {
    return undefined;
  }

  const status = (error.data as { status?: unknown }).status;
  return typeof status === "number" ? status : undefined;
}

function responseErrorCode(error: ApiError): string | undefined {
  if (error.code && error.code !== "REQUEST_FAILED") return error.code;
  if (!error.data || typeof error.data !== "object" || !("error" in error.data)) {
    return undefined;
  }

  const code = (error.data as { error?: unknown }).error;
  return typeof code === "string" ? code : undefined;
}

/**
 * Converts backend business errors into text that tells the user what to do next.
 * HTTP status alone is not enough: conversation-service uses business status 1082
 * for plan limits, while membership-service currently returns HTTP/business 409.
 */
export function getActionErrorFeedback(
  error: unknown,
  fallback: string,
): ActionErrorFeedback {
  if (!(error instanceof ApiError)) {
    return {
      message: fallback,
      planLimitReached: false,
      temporarilyUnavailable: false,
    };
  }

  const status = responseStatus(error);
  const errorCode = responseErrorCode(error);
  const normalized = error.message.toLowerCase();
  const planLimitReached =
    errorCode === "AGENT_LIMIT_REACHED" ||
    errorCode === "PLAN_UPGRADE_REQUIRED" ||
    errorCode === "PLAN_QUOTA_EXCEEDED" ||
    status === 1082 ||
    normalized.includes("plan_upgrade_required") ||
    normalized.includes("plan_quota_exceeded") ||
    normalized.includes("active teammate limit") ||
    normalized.includes("limit has been reached");
  const temporarilyUnavailable =
    errorCode === "PLAN_ENTITLEMENTS_UNAVAILABLE" ||
    error.status === 503 ||
    status === 1083 ||
    normalized.includes("plan limit is temporarily unavailable") ||
    normalized.includes("plan entitlements are temporarily unavailable");

  if (planLimitReached) {
    return {
      message: "Your workspace has reached this plan limit. Review your plan to add more.",
      planLimitReached: true,
      temporarilyUnavailable: false,
    };
  }

  if (temporarilyUnavailable) {
    return {
      message: "We could not check your plan limits. Try again in a moment.",
      planLimitReached: false,
      temporarilyUnavailable: true,
    };
  }

  return {
    message: error.message || fallback,
    planLimitReached: false,
    temporarilyUnavailable: false,
  };
}
