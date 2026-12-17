"use client";

import { RefObject } from "react";
import { Message } from "@/services/message.service";
import { ConversationDetailItem } from "@/services/conversation.service";
import { MessageBubble } from "./message-bubble";

interface MessageListProps {
  messages: Message[];
  isLoadingMessages: boolean;
  isLoadingMore?: boolean;
  hasMore?: boolean;
  aiProcessingStep?: string | null;
  selectedConversation: ConversationDetailItem | null;
  messagesEndRef: RefObject<HTMLDivElement | null>;
  scrollContainerRef?: RefObject<HTMLDivElement | null>;
  topSentinelRef?: RefObject<HTMLDivElement | null>;
  formatTimestamp: (isoString?: string) => string;
  highlightedMessageId?: string | null;
  currentUserId?: string;
  onToggleReaction?: (messageId: string, emoji: string) => void;
  onReplyMessage?: (message: Message) => void;
  onSelectQuotedMessage?: (originalMessageId: string) => void;
}

/** Kiểm tra 2 tin nhắn có thực sự cùng người gửi hay không */
function isSameSender(m1: Message | null, m2: Message | null): boolean {
  if (!m1 || !m2) return false;
  if (m1.direction !== m2.direction) return false;
  if (m1.sender_type !== m2.sender_type) return false;
  if (m1.sender_id && m2.sender_id && m1.sender_id !== m2.sender_id) return false;
  return true;
}

export function MessageList({
  messages,
  isLoadingMessages,
  isLoadingMore = false,
  hasMore = false,
  aiProcessingStep = null,
  selectedConversation,
  messagesEndRef,
  scrollContainerRef,
  topSentinelRef,
  formatTimestamp,
  highlightedMessageId,
  currentUserId,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
}: MessageListProps) {
  return (
    <div
      ref={scrollContainerRef}
      className="flex-1 px-5 py-4 overflow-y-auto space-y-4 no-scrollbar"
    >
      {/* Sentinel ở đầu: IntersectionObserver theo dõi div này để load thêm */}
      <div ref={topSentinelRef} className="h-1" />

      {/* Loading more indicator */}
      {isLoadingMore && (
        <div className="flex items-center justify-center py-2 text-xs text-slate-500">
          <span className="animate-spin mr-2">&#8987;</span> Loading more messages...
        </div>
      )}

      {/* Đầu cuộc hội thoại */}
      {!isLoadingMore && !hasMore && messages.length > 0 && (
        <div className="flex items-center justify-center py-2 text-[10px] text-slate-600">
          ―― Start of conversation ――
        </div>
      )}

      {/* Nội dung chính */}
      {isLoadingMessages ? (
        <div className="flex h-full items-center justify-center text-xs text-slate-500">
          <span className="animate-spin mr-2">&#8987;</span> Loading messages...
        </div>
      ) : messages.length === 0 ? (
        <div className="flex h-full items-center justify-center text-xs text-slate-500">
          There are no messages in this conversation yet.
        </div>
      ) : (
        messages.map((msg, index) => {
          const prevMsg = index > 0 ? messages[index - 1] : null;
          const nextMsg = index < messages.length - 1 ? messages[index + 1] : null;

          const isSameSenderAsPrev = isSameSender(prevMsg, msg);
          const isSameSenderAsNext = isSameSender(msg, nextMsg);

          // Chỉ hiện Header (Tên & Badge) ở tin nhắn ĐẦU TIÊN của nhóm
          const showSenderHeader = !isSameSenderAsPrev;
          // Chỉ hiện Avatar ở tin nhắn CUỐI CÙNG của nhóm
          const showAvatar = !isSameSenderAsNext;

          return (
            <MessageBubble
              key={msg.localImageSend?.id || msg.id}
              message={msg}
              showSenderHeader={showSenderHeader}
              showAvatar={showAvatar}
              contactAvatarUrl={selectedConversation?.contactAvatarUrl}
              contactName={selectedConversation?.contactName}
              formatTimestamp={formatTimestamp}
              onToggleReaction={msg.localImageSend && msg.localImageSend.phase !== "saved" ? undefined : onToggleReaction}
              onReplyMessage={msg.localImageSend && msg.localImageSend.phase !== "saved" ? undefined : onReplyMessage}
              onSelectQuotedMessage={onSelectQuotedMessage}
              isHighlighted={msg.id === highlightedMessageId}
              currentUserId={currentUserId}
            />
          );
        })
      )}

      {/* AI processing step indicator */}
      {aiProcessingStep && (
        <div className="flex items-center gap-2.5 py-2.5 px-4 rounded-2xl bg-indigo-950/40 border border-indigo-500/20 text-xs text-indigo-300 w-fit animate-pulse max-w-[65%] rounded-bl-xs shadow-md">
          <span className="inline-block animate-bounce text-sm">🤖</span>
          <span className="font-medium tracking-wide">{aiProcessingStep}</span>
        </div>
      )}

      <div ref={messagesEndRef} />
    </div>
  );
}
