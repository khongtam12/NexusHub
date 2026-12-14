"use client";

import { RefObject, useMemo } from "react";
import { InstagramBrandIcon, TelegramBrandIcon } from "@/components/icons/channel-brand-icons";
import { Message } from "@/services/message.service";
import { ConversationDetailItem } from "@/services/conversation.service";
import { ChatHeader } from "./ChatHeader";
import { MessageList } from "./MessageList";
import { ResolvedBanner } from "./ResolvedBanner";
import { MessageComposer } from "./MessageComposer";
import { ConversationComposerRouter } from "./ConversationComposerRouter";
import { useComposer } from "./hooks/use-composer";
import { useComposerMacros } from "@/features/dashboard/macros/hooks/use-composer-macros";
import { useMacroValues } from "@/features/dashboard/macros/hooks/use-macro-values";
import { useMacroLookups } from "@/features/dashboard/macros/hooks/use-macro-lookups";
import { useMacroRunner } from "@/features/dashboard/macros/hooks/use-macro-runner";
import type { EmailReplyTarget } from "../../utils/email-reply-target";
import { usePermissions } from "@/hooks/use-permissions";
import { PERMISSIONS } from "@/constants/permission-keys";
import type { CopilotDraftInsertion } from "@/services/knowledge-copilot.service";

interface ChatStreamProps {
  onStatusChanged: (id: string, status: string) => void;
  selectedCard: string;
  selectedConvId: string;
  selectedConversation: ConversationDetailItem | null;
  messages: Message[];
  isLoadingMessages: boolean;
  isLoadingMore?: boolean;
  hasMore?: boolean;
  replyText: string;
  onChangeReplyText: (text: string) => void;
  onSendMessage: (
    files?: File[],
    options?: { isInternal?: boolean; mentionedAgentIds?: string[] },
  ) => void;
  messagesEndRef: RefObject<HTMLDivElement | null>;
  scrollContainerRef?: RefObject<HTMLDivElement | null>;
  topSentinelRef?: RefObject<HTMLDivElement | null>;
  formatTimestamp: (isoString?: string) => string;
  selectedFiles?: File[];
  onSelectFiles?: (files: File[]) => void;
  onToggleReaction?: (messageId: string, emoji: string) => void;
  onReplyMessage?: (message: Message) => void;
  onSelectQuotedMessage?: (originalMessageId: string) => void;
  highlightedMessageId?: string | null;
  replyingToMessage?: Message | null;
  onCancelReply?: () => void;
  currentUserId?: string;
  tenantId?: string;
  currentUserRole?: string;
  viewers?: string[];
  typers?: string[];
  sendCommand?: (action: string, topic: string) => void;
  presenceEnabled?: boolean;
  aiProcessingStep?: string | null;
  onEmailSent?: () => void;
  emailReplyTarget?: EmailReplyTarget | null;
  onReplyEmailMessage?: (message: Message) => void;
  onCancelEmailReply?: () => void;
  copilotEmailDraft?: CopilotDraftInsertion;
  onConsumeCopilotDraft?: (id: string) => void;
  /** Handler có sẵn của inbox, dùng để chạy action "assign" / "chuyển team inbox" của macro. */
  onAssignAgent?: (agentId: string | null, options?: { silent?: boolean }) => Promise<boolean> | boolean | void;
  onChangeTeamInbox?: (inboxId: string) => Promise<boolean> | boolean | void;
  isDetailsOpen?: boolean;
  onToggleDetails?: () => void;
}

// ── Helpers ───────────────────────────────────────────────────────────────────

function resolveChannelBadge(normalizedChannel: string) {
  if (normalizedChannel === "email")
    return {
      icon: "✉️",
      label: "Email",
      style: "bg-indigo-500/15 text-indigo-400 border-indigo-500/20",
    };
  if (normalizedChannel === "whatsapp")
    return {
      icon: "📞",
      label: "WhatsApp",
      style: "bg-emerald-500/15 text-emerald-400 border-emerald-500/20",
    };
  if (normalizedChannel === "phone" || normalizedChannel === "sms")
    return {
      icon: "☎️",
      label: "Phone/SMS",
      style: "bg-rose-500/15 text-rose-400 border-rose-500/20",
    };
  if (normalizedChannel.includes("instagram"))
    return {
      icon: <InstagramBrandIcon className="h-3.5 w-3.5 shrink-0" />,
      label: "Instagram",
      style: "bg-pink-500/15 text-pink-400 border-pink-500/20",
    };
  if (normalizedChannel.includes("telegram"))
    return {
      icon: <TelegramBrandIcon className="h-3.5 w-3.5 shrink-0" />,
      label: "Telegram",
      style: "bg-sky-500/15 text-sky-400 border-sky-500/20",
    };
  if (normalizedChannel.includes("zalo"))
    return {
      icon: "📱",
      label: "Zalo",
      style: "bg-blue-500/15 text-blue-400 border-blue-500/20",
    };
  if (normalizedChannel.includes("widget") || normalizedChannel.includes("web"))
    return {
      icon: "🌐",
      label: "Web Widget",
      style: "bg-teal-500/15 text-teal-400 border-teal-500/20",
    };
  return {
    icon: "💬",
    label: "Messenger",
    style: "bg-sky-500/15 text-sky-400 border-sky-500/20",
  };
}

// ── Component ──────────────────────────────────────────────────────────────────

function ChannelLockedComposer({
  reason,
  status,
}: {
  reason?: string | null;
  status?: string | null;
}) {
  const normalizedStatus = (status || "").toUpperCase();
  const description =
    reason ||
    (normalizedStatus === "PAUSED"
      ? "The channel for this conversation is paused."
      : normalizedStatus === "DELETED"
        ? "The channel for this conversation was deleted."
        : "Unable to verify the channel status.");

  return (
    <div className="border-t border-white/5 bg-[#0d1017] p-4 shrink-0">
      <div className="rounded-xl border border-amber-500/25 bg-amber-500/10 px-4 py-3">
        <div className="flex items-start gap-3">
          <span className="mt-0.5 text-lg">⚠️</span>
          <div className="space-y-1">
            <p className="text-sm font-semibold text-amber-100">
              Messages cannot be sent from this conversation
            </p>
            <p className="text-xs leading-5 text-amber-100/80">
              {description} Please reactivate the channel or assign a suitable
              channel for this inbox.
            </p>
          </div>
        </div>
      </div>
    </div>
  );
}

export function ChatStream({
  onStatusChanged,
  selectedCard,
  selectedConvId,
  selectedConversation,
  messages,
  isLoadingMessages,
  isLoadingMore = false,
  hasMore = false,
  replyText,
  onChangeReplyText,
  onSendMessage,
  messagesEndRef,
  scrollContainerRef,
  topSentinelRef,
  formatTimestamp,
  selectedFiles: externalSelectedFiles,
  onSelectFiles: externalOnSelectFiles,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
  highlightedMessageId,
  replyingToMessage,
  onCancelReply,
  currentUserId,
  tenantId,
  currentUserRole,
  viewers = [],
  typers = [],
  sendCommand,
  presenceEnabled = true,
  aiProcessingStep = null,
  onEmailSent,
  emailReplyTarget,
  onReplyEmailMessage,
  onCancelEmailReply,
  copilotEmailDraft,
  onConsumeCopilotDraft,
  onAssignAgent,
  onChangeTeamInbox,
  isDetailsOpen = true,
  onToggleDetails,
}: ChatStreamProps) {
  const isEmailConversation =
    selectedConversation?.channelType?.toUpperCase() === "EMAIL";
  const isChannelLocked = selectedConversation?.channelCanSend === false;

  const channelType = selectedConversation?.channelType || selectedCard;
  const normalizedChannel = (channelType || "messenger").toLowerCase();
  const channelBadge = resolveChannelBadge(normalizedChannel);

  const composer = useComposer({
    selectedConvId,
    replyText,
    onChangeReplyText,
    onSendMessage,
    externalSelectedFiles,
    externalOnSelectFiles,
    tenantId,
    currentUserRole,
    inboxId: selectedConversation?.inboxId,
    sendCommand,
    presenceEnabled,
    channelType: selectedConversation?.channelType,
  });
  // Macros: danh sách theo team inbox của conversation và giá trị biến để chèn vào ô soạn tin.
  const composerMacros = useComposerMacros(selectedConversation?.inboxId);
  const macroValues = useMacroValues(selectedConversation);
  const { describeAction } = useMacroLookups();
  const runMacro = useMacroRunner({
    conversationId: selectedConvId || null,
    conversationStatus: selectedConversation?.status,
    assignAgent: onAssignAgent,
    changeInbox: onChangeTeamInbox,
  });
  const macroProps = useMemo(
    () => ({
      conversationId: selectedConvId || null,
      macros: composerMacros.macros,
      loading: composerMacros.loading,
      values: macroValues,
      onOpen: composerMacros.ensureFresh,
      run: runMacro,
      describeAction,
    }),
    [
      selectedConvId,
      composerMacros.macros,
      composerMacros.loading,
      composerMacros.ensureFresh,
      macroValues,
      runMacro,
      describeAction,
    ],
  );

  const handleReplyMessage = (message: Message) => {
    if (selectedConversation?.channelType?.toUpperCase() === "EMAIL") {
      onReplyEmailMessage?.(message);
      return;
    }

    onReplyMessage?.(message);
  };
  const viewerAgents = (viewers || [])
    .map((id) => composer.mentionableAgents.find((a) => a.id === id))
    .filter(Boolean);

  const typerAgents = (typers || [])
    .map((id) => composer.mentionableAgents.find((a) => a.id === id))
    .filter(Boolean);

  const { can } = usePermissions();
  const canReplyConversations = can(PERMISSIONS.inbox.replyConversations);

  // ── Trạng thái chưa chọn conversation ──────────────────────────────────────

  if (!selectedConvId) {
    return (
      <section className="flex flex-col bg-[#151A24] overflow-hidden">
        <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-2.5 bg-[#161B26] shrink-0">
          <span className="font-medium text-xs text-slate-400">
            No conversation selected
          </span>
          {onToggleDetails && (
            <button
              type="button"
              onClick={onToggleDetails}
              title={isDetailsOpen ? "Hide details sidebar" : "Show details sidebar"}
              aria-label={isDetailsOpen ? "Hide details sidebar" : "Show details sidebar"}
              className="flex h-7 w-7 items-center justify-center rounded-md text-slate-400 hover:bg-white/[0.07] hover:text-slate-100 transition cursor-pointer"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" className="h-3.5 w-3.5">
                <rect x="3" y="4" width="18" height="16" rx="2" />
                <path d="M15 4v16" />
              </svg>
            </button>
          )}
        </div>
        <div className="flex flex-1 items-center justify-center px-6">
          <div className="max-w-xs text-center">
            <p className="text-sm font-medium text-slate-300">
              Select a conversation
            </p>
            <p className="mt-1 text-xs text-slate-500">
              Pick a conversation from the list to read and reply.
            </p>
          </div>
        </div>
      </section>
    );
  }

  // ── Main layout ─────────────────────────────────────────────────────────────

  return (
    <section className="flex flex-col bg-[#151A24] overflow-hidden">
      <ChatHeader
        selectedConvId={selectedConvId}
        selectedCard={selectedCard}
        selectedConversation={selectedConversation}
        channelBadge={channelBadge}
        viewerAgents={viewerAgents}
        currentUserId={currentUserId}
        presenceEnabled={presenceEnabled}
        isDetailsOpen={isDetailsOpen}
        onToggleDetails={onToggleDetails}
      />

      <MessageList
        messages={messages}
        isLoadingMessages={isLoadingMessages}
        isLoadingMore={isLoadingMore}
        hasMore={hasMore}
        aiProcessingStep={aiProcessingStep}
        selectedConversation={selectedConversation}
        messagesEndRef={messagesEndRef}
        scrollContainerRef={scrollContainerRef}
        topSentinelRef={topSentinelRef}
        formatTimestamp={formatTimestamp}
        highlightedMessageId={highlightedMessageId}
        currentUserId={currentUserId}
        onToggleReaction={canReplyConversations ? onToggleReaction : undefined}
        // onReplyMessage={onReplyMessage}
        onSelectQuotedMessage={onSelectQuotedMessage}
        onReplyMessage={canReplyConversations ? handleReplyMessage : undefined}
      />

      {selectedConversation?.status === "RESOLVED" ? (
        <ResolvedBanner
          key={selectedConvId}
          selectedConvId={selectedConvId}
          onStatusChanged={onStatusChanged}
        />
      ) : isChannelLocked ? (
        <ChannelLockedComposer
          status={selectedConversation?.channelStatus}
          reason={selectedConversation?.channelUnavailableReason}
        />
      ) : (
        <ConversationComposerRouter
          key={JSON.stringify([tenantId, currentUserId, selectedConvId])}
          isEmail={isEmailConversation}
          conversationId={selectedConvId}
          customerEmail={
            selectedConversation?.emailFrom ||
            selectedConversation?.contactEmail ||
            ""
          }
          originalSubject={null}
          senderId={currentUserId}
          emailChannelCanSend={selectedConversation?.emailChannelCanSend}
          emailChannelStatus={selectedConversation?.emailChannelStatus}
          emailChannelUnavailableReason={
            selectedConversation?.emailChannelUnavailableReason
          }
          emailReplyTarget={emailReplyTarget}
          onCancelEmailReply={onCancelEmailReply}
          copilotDraft={copilotEmailDraft}
          onConsumeCopilotDraft={onConsumeCopilotDraft}
          onEmailSent={onEmailSent}
          macro={macroProps}
        >
          <MessageComposer
            replyText={replyText}
            onChangeReplyText={onChangeReplyText}
            showEmojiPicker={composer.showEmojiPicker}
            setShowEmojiPicker={composer.setShowEmojiPicker}
            showMentionPicker={composer.showMentionPicker}
            setShowMentionPicker={composer.setShowMentionPicker}
            setMentionRange={composer.setMentionRange}
            mentionActiveIndex={composer.mentionActiveIndex}
            setMentionActiveIndex={composer.setMentionActiveIndex}
            currentFiles={composer.currentFiles}
            isInternal={composer.isInternal}
            selectedMentionIds={composer.selectedMentionIds}
            filteredMentionAgents={composer.filteredMentionAgents}
            textareaRef={composer.textareaRef}
            fileInputRef={composer.fileInputRef}
            handleFileChange={composer.handleFileChange}
            handlePaste={composer.handlePaste}
            handleDrop={composer.handleDrop}
            attachmentAccept={composer.attachmentAccept}
            handleRemoveFile={composer.handleRemoveFile}
            updateMentionState={composer.updateMentionState}
            handleMentionSelect={composer.handleMentionSelect}
            handleSelectEmoji={composer.handleSelectEmoji}
            handleSend={composer.handleSend}
            handleLocalTyping={composer.handleLocalTyping}
            replyingToMessage={replyingToMessage}
            onCancelReply={onCancelReply}
            typerAgents={typerAgents}
            presenceEnabled={presenceEnabled}
            macro={macroProps}
          />
        </ConversationComposerRouter>
      )}
    </section>
  );
}
