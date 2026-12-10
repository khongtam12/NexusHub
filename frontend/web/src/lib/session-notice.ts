export type SessionEndReason = "session-ended" | "account-suspended";
export type SessionNoticeReason = SessionEndReason | "password-changed" | "password-reset";

export const ACCOUNT_SUSPENDED_CODE = 1021;
const SESSION_END_NOTICE_KEY = "nexushub:session-end-notice";
const SESSION_END_NOTICE_TTL_MS = 60_000;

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
  return reason && Object.prototype.hasOwnProperty.call(NOTICES, reason)
    ? NOTICES[reason as SessionNoticeReason]
    : null;
}

export function markSessionEnded(loginPath: string): boolean {
  try {
    sessionStorage.setItem(SESSION_END_NOTICE_KEY, JSON.stringify({ loginPath, at: Date.now() }));
    return true;
  } catch {
    return false;
  }
}

export function clearSessionEndedNotice(): void {
  try {
    sessionStorage.removeItem(SESSION_END_NOTICE_KEY);
  } catch {
    // ignore storage errors
  }
}

export function consumeSessionEndedNotice(loginPath: string): boolean {
  try {
    const raw = sessionStorage.getItem(SESSION_END_NOTICE_KEY);
    if (!raw) return false;
    sessionStorage.removeItem(SESSION_END_NOTICE_KEY);
    const marker = JSON.parse(raw) as { loginPath?: unknown; at?: unknown };
    if (marker?.loginPath !== loginPath || typeof marker.at !== "number") return false;
    const age = Date.now() - marker.at;
    return age >= 0 && age < SESSION_END_NOTICE_TTL_MS;
  } catch {
    return false;
  }
}
