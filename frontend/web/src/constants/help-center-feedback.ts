export type HelpCenterFeedbackReason = "OUTDATED" | "MISSING_INFO" | "UNCLEAR" | "DID_NOT_SOLVE" | "OTHER";

export const HELP_CENTER_FEEDBACK_REASONS: { value: HelpCenterFeedbackReason; label: string }[] = [
  { value: "OUTDATED", label: "Outdated" },
  { value: "MISSING_INFO", label: "Missing information" },
  { value: "UNCLEAR", label: "Hard to understand" },
  { value: "DID_NOT_SOLVE", label: "Didn't solve my problem" },
  { value: "OTHER", label: "Other" },
];

export const HELP_CENTER_FEEDBACK_COMMENT_MAX = 500;

export function helpCenterFeedbackReasonLabel(reason: HelpCenterFeedbackReason | null): string {
  if (!reason) return "No reason given";
  return HELP_CENTER_FEEDBACK_REASONS.find((r) => r.value === reason)?.label ?? reason;
}
