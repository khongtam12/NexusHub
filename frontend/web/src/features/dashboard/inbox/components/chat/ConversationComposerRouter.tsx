"use client";

import type { ReactNode } from "react";
import { EmailComposer } from "./EmailComposer";

type ConversationComposerRouterProps = {
  isEmail: boolean;
  conversationId: string;
  customerEmail: string;
  originalSubject?: string | null;
  emailChannelCanSend?: boolean;
  emailChannelStatus?: string | null;
  emailChannelUnavailableReason?: string | null;
  onEmailSent?: () => void;
  children: ReactNode;
};

function EmailChannelLockedComposer({
  status,
  reason,
}: {
  status?: string | null;
  reason?: string | null;
}) {
  const normalizedStatus = (status || "UNKNOWN").toUpperCase();
  const description =
    reason ||
    (normalizedStatus === "PAUSED"
      ? "The email channel for this conversation is paused."
      : normalizedStatus === "DELETED"
        ? "The email channel for this conversation was deleted."
        : normalizedStatus === "MOVED"
          ? "The email channel no longer belongs to this conversation inbox."
          : "Unable to verify the email channel status.");

  return (
    <div className="border-t border-white/5 bg-[#0d1017] p-4 shrink-0">
      <div className="rounded-xl border border-amber-500/25 bg-amber-500/10 px-4 py-3">
        <div className="flex items-start gap-3">
          <span className="mt-0.5 text-lg">⚠️</span>
          <div className="space-y-1">
            <p className="text-sm font-semibold text-amber-100">
              Email cannot be sent from this conversation
            </p>
            <p className="text-xs leading-5 text-amber-100/80">
              {description} Please reactivate the previous channel or assign/create a suitable email channel for this inbox.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}

export function ConversationComposerRouter({
  isEmail,
  conversationId,
  customerEmail,
  originalSubject,
  emailChannelCanSend = true,
  emailChannelStatus,
  emailChannelUnavailableReason,
  onEmailSent,
  children,
}: ConversationComposerRouterProps) {
  if (isEmail) {
    if (!emailChannelCanSend) {
      return (
        <EmailChannelLockedComposer
          status={emailChannelStatus}
          reason={emailChannelUnavailableReason}
        />
      );
    }

    return (
      <EmailComposer
        key={conversationId}
        conversationId={conversationId}
        customerEmail={customerEmail}
        originalSubject={originalSubject}
        onSent={onEmailSent}
      />
    );
  }

  return <>{children}</>;
}
