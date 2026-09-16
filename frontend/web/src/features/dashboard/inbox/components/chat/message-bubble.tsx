"use client";

import { useMemo, useState } from "react";
import {
  Message,
  getReactionUserName,
  getReactionUserAvatar,
} from "@/services/message.service";
import { DeliveryStatusBadge } from "./delivery-status-badge";
import { MessageBodyRenderer } from "./message-body-renderer";
import { MessageAttachmentsRenderer } from "./message-attachments-renderer";

interface MessageBubbleProps {
  message: Message;
  formatTimestamp: (isoString?: string) => string;
  onToggleReaction?: (messageId: string, emoji: string) => void;
  onReplyMessage?: (message: Message) => void;
  onSelectQuotedMessage?: (originalMessageId: string) => void;
  isHighlighted?: boolean;
  showSenderHeader?: boolean;
  showAvatar?: boolean;
  currentUserId?: string;
  contactAvatarUrl?: string;
}

const QUICK_EMOJIS = ["👍", "❤️", "😂", "😮", "😢", "😡"];

const isSystemFilePreview = (content?: string) => {
  if (!content) return true;
  const trimmed = content.trim();
  return (
    /^📷 \[\d* ?hình ảnh\]$/i.test(trimmed) ||
    /^📎 \[Tệp.*\]$/i.test(trimmed) ||
    /^\[Đính kèm \d+ file.*\]$/i.test(trimmed) ||
    /^\[File đính kèm.*\]$/i.test(trimmed)
  );
};

export function MessageBubble({
  message,
  formatTimestamp,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
  isHighlighted = false,
  showSenderHeader = true,
  showAvatar = true,
  currentUserId,
  contactAvatarUrl,
}: MessageBubbleProps) {
  const [isExpanded, setIsExpanded] = useState(false);

  const isSystem = message.sender_type === "SYSTEM" || message.message_type === "SYSTEM";
  const isCustomer = !isSystem && (message.sender_type === "CUSTOMER" || message.direction === "INBOUND");
  const isBot = !isSystem && message.sender_type === "BOT";
  const isAgent = !isSystem && !isBot && (message.sender_type === "AGENT" || message.direction === "OUTBOUND");
  const isInternal = !isSystem && (message.direction === "INTERNAL" || message.is_internal);

  const customerAvatar = message.sender_avatar || contactAvatarUrl;
  const plainText = useMemo(() => {
    if (message.content?.trim()) return message.content.trim();
    if (message.content_html?.trim()) {
      return message.content_html.replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim();
    }
    return "";
  }, [message.content, message.content_html]);

  const hasBody = Boolean(message.content_html?.trim() || message.content?.trim());
  const isLongMessage = plainText.length > 600;
  const payloadSubject =
    typeof message.payload?.subject === "string" ? message.payload.subject.trim() : "";
  const shouldShowEmailSubject = message.message_type === "EMAIL" && Boolean(payloadSubject);
  const hasReplyPreview = Boolean(
    message.reply?.original_message_id?.trim() || message.reply?.content?.trim()
  );
  const replyPreview = message.reply?.content?.trim() || payloadSubject || "(no subject)";

  const reactionGroups = useMemo(() => {
    if (!message.reactions || message.reactions.length === 0) return [];
    const map = new Map<
      string,
      {
        emoji: string;
        count: number;
        users: { name: string; avatar?: string }[];
        hasReacted: boolean;
      }
    >();

    message.reactions.forEach((r) => {
      const existing = map.get(r.emoji) || {
        emoji: r.emoji,
        count: 0,
        users: [],
        hasReacted: false,
      };
      existing.count += 1;
      const userName = getReactionUserName(r as unknown as Record<string, unknown>);
      const userAvatar = getReactionUserAvatar(r as unknown as Record<string, unknown>);
      existing.users.push({
        name: userName,
        avatar: userAvatar,
      });
      if (r.user_id === currentUserId) existing.hasReacted = true;
      map.set(r.emoji, existing);
    });

    return Array.from(map.values());
  }, [message.reactions, currentUserId]);

  if (isSystem) {
    return (
      <div id={`msg-${message.id}`} className="flex justify-center my-3 w-full scroll-mt-20 transition-all duration-300">
        <span className="bg-slate-800/40 text-slate-400 text-[11px] px-3.5 py-1.5 rounded-full border border-white/5 font-semibold tracking-wide shadow-sm">
          📢 {message.content}
        </span>
      </div>
    );
  }

  return (
    <div
      id={`msg-${message.id}`}
      className={[
        "flex items-end gap-3 w-full transition-all duration-300 scroll-mt-20",
        isCustomer ? "justify-start" : "justify-end",
      ].join(" ")}
    >
      {isCustomer && !isBot &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-white/10 bg-slate-800 overflow-hidden flex items-center justify-center text-xs font-bold text-slate-200 shadow-sm">
            {customerAvatar ? (
              <img src={customerAvatar} alt="Customer" className="h-full w-full object-cover" />
            ) : (
              "👤"
            )}
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      {isBot &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-indigo-500/40 bg-indigo-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            🤖
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      <div
        className={[
          "group relative flex flex-col max-w-[65%] rounded-2xl shadow-lg transition-all duration-300",
          showSenderHeader ? "p-4" : "px-4 py-3",
          isHighlighted
            ? "ring-2 text-white scale-[1.03] z-20"
            : isInternal
              ? "bg-amber-950/40 border border-amber-500/30 text-amber-100 rounded-br-xs"
              : isCustomer
                ? "bg-[#1c2230] border border-white/5 text-slate-100 rounded-bl-xs"
                : isBot
                  ? "bg-gradient-to-br from-indigo-950/90 to-slate-900 border border-indigo-500/30 text-indigo-100 rounded-bl-xs"
                  : "bg-gradient-to-r from-sky-600 to-blue-600 text-white rounded-br-xs",
        ].join(" ")}
      >
        <div className="absolute -top-3.5 right-3 hidden group-hover:flex items-center gap-1 bg-[#202028] border border-white/15 p-1 rounded-full shadow-2xl z-20 animate-in fade-in duration-150">
          {onToggleReaction &&
            QUICK_EMOJIS.map((emoji) => (
              <button
                key={emoji}
                onClick={() => onToggleReaction(message.id, emoji)}
                className="h-6 w-6 rounded-full hover:bg-white/15 flex items-center justify-center text-xs transition transform hover:scale-125 cursor-pointer"
                title={`React with ${emoji}`}
              >
                {emoji}
              </button>
            ))}
          {onReplyMessage && (
            <button
              onClick={() => onReplyMessage?.(message)}
              className="h-6 px-2 rounded-full hover:bg-sky-500/30 text-sky-300 flex items-center gap-1 text-[11px] font-semibold transition cursor-pointer border-l border-white/10"
              title="Reply to this message"
            >
              <span>↩</span>
              <span>Reply</span>
            </button>
          )}
        </div>

        {showSenderHeader && (
          <div className="flex items-center justify-between gap-2 pb-1.5 border-b border-white/5 mb-2">
            <div className="flex items-center gap-1.5">
              <span className="text-[11px] font-bold tracking-tight">
                {message.sender_name || (isCustomer ? "Customer" : isBot ? "Fin AI Bot" : "Agent")}
              </span>
              <span
                className={[
                  "px-1.5 py-0.2 rounded text-[9px] font-extrabold uppercase tracking-wider",
                  isInternal
                    ? "bg-amber-500/20 text-amber-200 border border-amber-500/30"
                    : isCustomer
                      ? "bg-slate-700/60 text-slate-300 border border-slate-600/30"
                      : isBot
                        ? "bg-indigo-500/30 text-indigo-300 border border-indigo-400/30"
                        : "bg-white/20 text-white border border-white/20",
                ].join(" ")}
              >
                {isInternal ? "INTERNAL NOTE" : isCustomer ? "CUSTOMER" : isBot ? "AI BOT" : "AGENT"}
              </span>
            </div>
          </div>
        )}

        {isInternal && (
          <div className="mb-1 flex items-center gap-1 text-[10px] font-bold text-amber-300">
            <span>🔒</span>
            <span>INTERNAL NOTE</span>
          </div>
        )}



        {hasReplyPreview && message.reply && (
          <div
            onClick={() =>
              message.reply?.original_message_id &&
              onSelectQuotedMessage?.(message.reply.original_message_id)
            }
            title="Click to scroll to the original message"
            className="mb-2.5 p-2.5 rounded-xl bg-indigo-500/10 hover:bg-indigo-500/20 border border-indigo-500/30 text-xs shadow-inner cursor-pointer transition-all duration-200 group/quote active:scale-[0.98]"
          >
            <div className="font-bold text-[11px] text-indigo-300 mb-0.5 flex items-center justify-between gap-1">
              <span>{message.reply.sender_name || "Original message"}</span>
            </div>
            <div className="text-[11px] text-slate-300/90 italic truncate leading-snug">
              "{replyPreview}"
            </div>
          </div>
        )}
        {shouldShowEmailSubject && (
          <div className="mb-2 rounded-lg border border-white/10 bg-white/5 px-2.5 py-1.5 text-[11px] leading-snug">
            <span className={isAgent ? "font-bold text-sky-100/80" : "font-bold text-slate-300"}>
              Subject:
            </span>{" "}
            <span className={isAgent ? "text-white/95" : "text-slate-100"}>
              {payloadSubject}
            </span>
          </div>
        )}

        {hasBody && (
          <div className="relative">
            <div
              className="transition-all duration-300"
              style={
                !isExpanded && isLongMessage
                  ? {
                    maxHeight: "260px",
                    overflow: "hidden",
                    WebkitMaskImage: "linear-gradient(to bottom, black 65%, transparent 100%)",
                    maskImage: "linear-gradient(to bottom, black 65%, transparent 100%)",
                  }
                  : {}
              }
            >
              <MessageBodyRenderer message={message} />
            </div>

            {isLongMessage && !isExpanded && (
              <div className="absolute bottom-1 left-0 right-0 flex items-center justify-center z-10">
                <button
                  onClick={() => setIsExpanded(true)}
                  className="px-3 py-1 text-[11px] font-bold text-sky-300 bg-[#121620]/90 hover:bg-sky-500 hover:text-white rounded-full shadow-lg border border-sky-400/40 backdrop-blur-sm transition cursor-pointer active:scale-95 flex items-center gap-1"
                >
                  <span>Xem thêm</span>
                </button>
              </div>
            )}

            {isLongMessage && isExpanded && (
              <div className="mt-2 pt-1 border-t border-white/10 flex justify-end">
                <button
                  onClick={() => setIsExpanded(false)}
                  className="text-[11px] font-semibold text-sky-300 hover:text-white hover:underline cursor-pointer flex items-center gap-1"
                >
                  <span>▲</span>
                  <span>Show less</span>
                </button>
              </div>
            )}
          </div>
        )}

        <MessageAttachmentsRenderer message={message} />

        {reactionGroups.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 mt-2 pt-1.5 border-t border-white/10">
            {reactionGroups.map((g) => (
              <div key={g.emoji} className="relative group/badge inline-block">
                <button
                  onClick={() => onToggleReaction?.(message.id, g.emoji)}
                  className={[
                    "flex items-center gap-1 px-2 py-0.5 rounded-full text-[11px] border transition cursor-pointer active:scale-95",
                    g.hasReacted
                      ? "bg-sky-500/30 border-sky-400/50 text-sky-200 font-semibold shadow-sm"
                      : "bg-white/10 border-white/15 text-slate-200 hover:bg-white/20",
                  ].join(" ")}
                >
                  <span>{g.emoji}</span>
                  <span className="font-bold text-[10px]">{g.count}</span>
                </button>

                <div className="absolute bottom-full left-1/2 -translate-x-1/2 mb-1.5 hidden group-hover/badge:flex flex-col gap-1.5 bg-[#181820] text-white border border-white/15 p-2.5 rounded-xl shadow-2xl z-30 min-w-[140px] max-w-[200px] animate-in fade-in duration-150 pointer-events-none">
                  <div className="flex items-center gap-1.5 pb-1 border-b border-white/10 text-[10px] font-bold text-slate-300">
                    <span>{g.emoji}</span>
                    <span>{g.count} người đã thả cảm xúc:</span>
                  </div>
                  <div className="flex flex-col gap-1.5 max-h-36 overflow-y-auto pr-1">
                    {g.users.map((u, i) => (
                      <div key={i} className="flex items-center gap-2">
                        <div className="h-5 w-5 rounded-full bg-sky-600 shrink-0 overflow-hidden flex items-center justify-center text-[10px] font-bold text-white border border-white/20">
                          {u.avatar ? (
                            <img src={u.avatar} alt={u.name} className="h-full w-full object-cover" />
                          ) : (
                            u.name.charAt(0).toUpperCase()
                          )}
                        </div>
                        <span className="text-[11px] text-slate-100 font-medium truncate leading-tight">
                          {u.name}
                        </span>
                      </div>
                    ))}
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}

        <div className="flex items-center justify-end gap-2 mt-2 pt-1 border-t border-white/5 text-[10px] text-slate-300/80">
          <span>{formatTimestamp(message.sent_at)}</span>
          {(isAgent || message.direction === "OUTBOUND") && (
            <DeliveryStatusBadge status={message.delivery_status} />
          )}
        </div>
      </div>

      {isAgent &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-sky-400/30 bg-sky-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            🎧
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}
    </div>
  );
}
