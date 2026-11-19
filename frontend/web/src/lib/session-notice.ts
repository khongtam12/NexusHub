export type SessionEndReason = "session-ended" | "account-suspended";
export type SessionNoticeReason = SessionEndReason | "password-changed" | "password-reset";

export const ACCOUNT_SUSPENDED_CODE = 1021;

export interface SessionNotice {
  message: string;
  tone: "error" | "success";
}

const NOTICES: Record<SessionNoticeReason, SessionNotice> = {
  "session-ended": { message: "Your session has ended. Please sign in again.", tone: "error" },
  "account-suspended": {
    message: "Your account has been suspended. Please contact your workspace administrator.",
    tone: "error",
  },
  "password-changed": { message: "Password changed. Please sign in again.", tone: "success" },
  "password-reset": { message: "Password reset. Please sign in with your new password.", tone: "success" },
};

export function getSessionNotice(reason: string | null): SessionNotice | null {
  return reason && reason in NOTICES ? NOTICES[reason as SessionNoticeReason] : null;
}
