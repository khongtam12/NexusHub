import { ApiError } from "@/services/api";
import type { BillingOrder } from "@/services/subscription.service";

const BILLING_MESSAGES: Array<[RegExp, string]> = [
  [/SUBSCRIPTION_NOT_FOUND/i, "Subscription details are not available for this workspace yet. Refresh the page and try again."],
  [/PLAN_NOT_FOUND/i, "This plan is no longer available. Refresh the plan list and choose another plan."],
  [/PLAN_PRICE_NOT_CONFIGURED|NO ACTIVE PRICE/i, "This plan does not have a price for the selected billing period yet. Choose another billing period or contact support."],
  [/PRICE_CHANGED/i, "Plan pricing was just updated. Please review the updated total before paying."],
  [/OPEN_ORDER_PRICE_MISMATCH/i, "An unpaid order is still open at the previous price. Resume that order in Payment history to pay the locked amount, or cancel it first to checkout at the new price."],
  [/PLAN_ALREADY_ACTIVE/i, "This workspace is already using that plan and billing period."],
  [/PAYMENT_RECOVERY_REQUIRED|CURRENT UNPAID SUBSCRIPTION/i, "Finish or cancel the current unpaid order before changing plans."],
  [/PAID_NEXT_PERIOD_ALREADY_SCHEDULED|NEXT BILLING PERIOD IS ALREADY PAID/i, "A plan is already scheduled for the next billing period. Review the scheduled change before buying another plan."],
  [/PAYMENT_PROCESSING|SUCCESSFUL PAYMENT IS STILL APPLYING/i, "Your payment was received and the plan is still being applied. Wait a moment, then check again."],
  [/UK_BILLING_ORDER_ONE_OPEN_PER_TENANT|DUPLICATE KEY.*BILLING_ORDER/i, "Another payment order is already open for this workspace. Refresh the payment history and continue or cancel that order first."],
  [/PAYMENT_PROVIDER_UNAVAILABLE/i, "The configured payment method is temporarily unavailable. Try again shortly."],
  [/APIPAY_NOT_CONFIGURED/i, "Online payment is not configured yet. Contact the workspace administrator."],
  [/APIPAY_UNSUPPORTED_CURRENCY/i, "APIpay currently accepts this checkout in VND only."],
  [/APIPAY_CHECKOUT_FAILED|APIPAY IS TEMPORARILY UNAVAILABLE/i, "APIpay could not open a payment page. Try again in a moment."],
  [/APIPAY_INVALID_RESPONSE/i, "APIpay returned incomplete payment information. No payment was recorded; please try again."],
  [/ORDER_NOT_FOUND/i, "This payment order could not be found. Refresh the order list."],
  [/ORDER_CANNOT_BE_RETRIED/i, "This order cannot be retried in its current state."],
  [/ORDER_CANNOT_BE_CANCELED/i, "Only an unpaid order can be canceled."],
  [/ORDER_NOT_PAYABLE/i, "This order is no longer waiting for payment."],
  [/ORDER_EXPIRED/i, "This payment order has expired. Start a new checkout."],
  [/PAYMENT_ATTEMPT_NOT_FOUND/i, "The payment attempt could not be found. Start a new checkout."],
  [/MOCK PAYMENT CONFIRMATION IS DISABLED/i, "Test payment confirmation is not available in this environment."],
  [/TARGETPLANCODE IS REQUIRED|BILLINGCYCLE IS REQUIRED|IDEMPOTENCYKEY/i, "The checkout information is incomplete. Return to the plan list and try again."],
  [/AUTHENTICATED USER IS REQUIRED/i, "Your session could not be verified. Sign in again before continuing."],
];

function rawApiMessage(error: ApiError): string {
  return `${error.code} ${error.message}`;
}

export function isPriceChangedError(error: unknown): boolean {
  if (error instanceof ApiError) {
    return /PRICE_CHANGED/i.test(rawApiMessage(error));
  }
  if (error instanceof Error) {
    return /PRICE_CHANGED/i.test(error.message);
  }
  return false;
}

/** Maps backend/provider details to an instruction a workspace owner can act on. */
export function getBillingErrorMessage(
  error: unknown,
  fallback = "The billing action could not be completed. Try again.",
): string {
  const raw = error instanceof ApiError
    ? rawApiMessage(error)
    : error instanceof Error
      ? error.message
      : typeof error === "string"
        ? error
        : "";

  for (const [pattern, message] of BILLING_MESSAGES) {
    if (pattern.test(raw)) return message;
  }

  if (error instanceof ApiError) {
    if (error.status === 502 || error.status === 503 || error.status === 504) {
      return "The payment service is temporarily unavailable. Try again shortly.";
    }
    if (error.status === 409) {
      return "This billing action conflicts with the current order or subscription state. Refresh the page and try again.";
    }
    if (error.status === 403) {
      return "You do not have permission to manage billing for this workspace.";
    }
  }

  // Do not expose stack traces, Java exception names, SQL messages, or raw codes.
  if (
    !raw ||
    /(?:EXCEPTION|ORG\.|JAVA\.|SQLSTATE|CONSTRAINT|INTERNAL_SERVER_ERROR|^[A-Z][A-Z0-9_]{3,}(?::|$))/i.test(raw)
  ) {
    return fallback;
  }
  return error instanceof ApiError ? error.message : fallback;
}

export function getBillingOrderStatusMessage(order: BillingOrder): string {
  if (order.status === "NEEDS_REVIEW") {
    return "Payment was received, but this order needs support review before the plan can be activated.";
  }
  if (order.status === "PAYMENT_FAILED") {
    return getBillingErrorMessage(
      order.latestPayment?.failureMessage || order.latestPayment?.failureCode,
      "The payment attempt failed. Try the payment again.",
    );
  }
  if (order.status === "EXPIRED") {
    return "This payment order expired before payment was confirmed. Start a new checkout.";
  }
  if (order.fulfillmentError) {
    return getBillingErrorMessage(
      order.fulfillmentError,
      "Payment was received, but the plan could not be applied automatically. Contact support with the order number.",
    );
  }
  return "This payment could not be completed automatically. Review the order before trying again.";
}
