export type SessionEndReason = "session-ended" | "account-suspended";
export type SessionNoticeReason = SessionEndReason | "password-changed" | "password-reset";

// Trùng với ErrorCode.ACCOUNT_SUSPENDED của identity-service.
export const ACCOUNT_SUSPENDED_CODE = 1021;

export interface SessionNotice {
  message: string;
  tone: "error" | "success";
}

const NOTICES: Record<SessionNoticeReason, SessionNotice> = {
  "session-ended": { message: "Phiên đăng nhập đã kết thúc. Vui lòng đăng nhập lại.", tone: "error" },
  "account-suspended": {
    message: "Tài khoản của bạn đã bị tạm khoá. Vui lòng liên hệ quản trị viên để được hỗ trợ.",
    tone: "error",
  },
  // The change-password UI is English-only by decision.
  "password-changed": { message: "Password changed. Please sign in again.", tone: "success" },
  "password-reset": { message: "Password reset. Please sign in with your new password.", tone: "success" },
};

export function getSessionNotice(reason: string | null): SessionNotice | null {
  return reason && reason in NOTICES ? NOTICES[reason as SessionNoticeReason] : null;
}
