"use client";

import type { ReactNode } from "react";
import { EmailComposer } from "./EmailComposer";
import { EmailReplyTarget } from "../../utils/email-reply-target";
import type { ComposerMacroProps } from "@/features/dashboard/macros/types";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import type { CopilotDraftInsertion } from "@/services/knowledge-copilot.service";

type ConversationComposerRouterProps = {
  isEmail: boolean;
  conversationId: string;
  customerEmail: string;
  originalSubject?: string | null;
  originalMessageId?: string | null;
  originalReferences?: string | null;
  senderId?: string;
  emailChannelCanSend?: boolean;
  emailChannelStatus?: string | null;
  emailChannelUnavailableReason?: string | null;
  onEmailSent?: () => void;
  children: ReactNode;
  emailReplyTarget?: EmailReplyTarget | null;
  onCancelEmailReply?: () => void;
  macro?: ComposerMacroProps;
  copilotDraft?: CopilotDraftInsertion;
  onConsumeCopilotDraft?: (id: string) => void;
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
  originalMessageId,
  originalReferences,
  senderId,
  emailChannelCanSend = true,
  emailChannelStatus,
  emailChannelUnavailableReason,
  onEmailSent,
  children,
  emailReplyTarget,
  onCancelEmailReply,
  macro,
  copilotDraft,
  onConsumeCopilotDraft,
}: ConversationComposerRouterProps) {
  const { can } = usePermissions();
  const canReplyToCustomer = can(PERMISSIONS.inbox.replyConversations);

  if (isEmail) {
    if (!canReplyToCustomer) {
      return (
        <div className="border-t border-white/5 bg-[#0d1017] p-4 shrink-0">
          <div className="rounded-xl border border-white/10 bg-white/[0.03] px-4 py-3 text-xs text-slate-400">
            You do not have permission to reply to customer emails.
          </div>
        </div>
      );
    }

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
        conversationId={conversationId}
        customerEmail={emailReplyTarget?.from || customerEmail}
        originalSubject={emailReplyTarget?.subject || originalSubject}
        originalMessageId={emailReplyTarget?.providerMessageId || originalMessageId}
        originalReferences={emailReplyTarget?.references || originalReferences}
        replyTarget={emailReplyTarget}
        senderId={senderId}
        onCancelReply={onCancelEmailReply}
        onSent={onEmailSent}
        macro={macro}
        copilotDraft={copilotDraft}
        onConsumeCopilotDraft={onConsumeCopilotDraft}
      />
    );
  }

  return <>{children}</>;
}
