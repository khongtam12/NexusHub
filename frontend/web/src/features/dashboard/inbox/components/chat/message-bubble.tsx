"use client";

import { useMemo, useState } from "react";
import {
  Attachment,
  Message,
  getReactionUserName,
  getReactionUserAvatar,
  isPrivateChatAttachment,
  needsSignedAttachmentUrl,
  resolveMessageTimestamp,
} from "@/services/message.service";
import { useSignedAttachmentLinks } from "../../hooks/use-signed-attachment-links";
import { DeliveryStatusBadge } from "./delivery-status-badge";
import { MessageBodyRenderer } from "./message-body-renderer";
import { MessageAttachmentsRenderer } from "./message-attachments-renderer";
import { Avatar } from "@/components/ui/avatar";
import { KnowledgeMediaRenderer } from "./knowledge-media-renderer";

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
  contactName?: string;
}

const QUICK_EMOJIS = ["\u{1F44D}", "\u2764\uFE0F", "\u{1F602}", "\u{1F62E}", "\u{1F622}", "\u{1F621}"];


const isFacebookAttachmentPlaceholder = (content?: string) =>
  Boolean(content?.trim().match(/^\[Facebook\s+.+?\s+attachment\]$/i));

const isAttachmentPlaceholder = (content?: string) => {
  const trimmed = content?.trim();
  if (!trimmed) return false;
  return (
    isFacebookAttachmentPlaceholder(trimmed) ||
    /^\[(Image|File|Video|Audio|Attachment)\]$/i.test(trimmed) ||
    /^\[File:\s*.+\]$/i.test(trimmed) ||
    /^\[[0-9]+\s+(images|attachments)\]$/i.test(trimmed)
  );
};

const getAttachmentUrl = (att: Attachment, s3BaseUrl?: string) =>
  isPrivateChatAttachment(att) ? "" : att.file_url ||
  (att as unknown as Record<string, string>).fileUrl ||
  (att as unknown as Record<string, string>).url ||
  (att.storage_key ? `${s3BaseUrl || ""}/${att.storage_key}` : "");

const attachmentKind = (att: Attachment) =>
  (att.attachment_kind || att.facebook_type || "").toLowerCase();

const isStickerAttachment = (att: Attachment) =>
  attachmentKind(att) === "sticker" ||
  att.file_name?.toLowerCase().includes("sticker") ||
  Boolean(att.facebook_payload?.sticker_id);

const isImageAttachment = (att: Attachment) =>
  !isStickerAttachment(att) &&
  (att.mime_type?.startsWith("image/") ||
    /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || ""));

const isGeneratedFacebookFileName = (name?: string) =>
  Boolean(name?.trim().match(/^facebook-(file|image|sticker|video|audio)-\d+/i));

const displayAttachmentName = (att?: Attachment) =>
  att && !isStickerAttachment(att) && !isGeneratedFacebookFileName(att.file_name)
    ? att.file_name
    : "";

const attachmentPreviewText = (attachments?: Attachment[]) => {
  if (!attachments || attachments.length === 0) return "";
  if (attachments.length === 1) {
    return isImageAttachment(attachments[0])
      ? "Image attachment"
      : displayAttachmentName(attachments[0]) || "Attachment";
  }
  const allImages = attachments.every(isImageAttachment);
  return allImages ? `${attachments.length} image attachments` : `${attachments.length} attachments`;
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
  contactName,
}: MessageBubbleProps) {
  const [isExpanded, setIsExpanded] = useState(false);

  const isSystem = message.sender_type === "SYSTEM" || message.message_type === "SYSTEM";
  const isCustomer = !isSystem && (message.sender_type === "CUSTOMER" || message.direction === "INBOUND");
  const isBot = !isSystem && message.sender_type === "BOT";
  const isAgent = !isSystem && !isBot && (message.sender_type === "AGENT" || message.direction === "OUTBOUND");
  const isInternal = !isSystem && (message.direction === "INTERNAL" || message.is_internal);

  const customerAvatar = message.sender_avatar || contactAvatarUrl;
  const resolvedSenderName =
    message.sender_name?.trim() ||
    (isCustomer ? contactName?.trim() || "Customer" : isBot ? "Fin AI Bot" : "Agent");
  const hideDuplicateRoleBadge =
    !isInternal && isCustomer && resolvedSenderName.toLowerCase() === "customer";
  const plainText = useMemo(() => {
    if (message.content?.trim()) return message.content.trim();
    if (message.content_html?.trim()) {
      return message.content_html.replace(/<[^>]*>/g, " ").replace(/\s+/g, " ").trim();
    }
    return "";
  }, [message.content, message.content_html]);

  const hasAttachments = Boolean(message.attachments && message.attachments.length > 0);
  const hasBody = Boolean(
    message.content_html?.trim() ||
    (message.content?.trim() && !(hasAttachments && isAttachmentPlaceholder(message.content)))
  );
  const isLongMessage = plainText.length > 600;
  const isHtmlEmail = Boolean(message.content_html?.trim());
  const payloadSubject =
    typeof message.payload?.subject === "string" ? message.payload.subject.trim() : "";
  const shouldShowEmailSubject = message.message_type === "EMAIL" && Boolean(payloadSubject);
  const replyAttachments = message.reply?.attachments || [];
  const hasReplyAttachments = replyAttachments.length > 0;
  const hasReplyPreview = Boolean(
    message.reply?.original_message_id?.trim() || message.reply?.content?.trim() || hasReplyAttachments
  );
  const replyPreview =
    hasReplyAttachments && isAttachmentPlaceholder(message.reply?.content)
      ? attachmentPreviewText(replyAttachments)
      : message.reply?.content?.trim() || attachmentPreviewText(replyAttachments) || payloadSubject || "(no subject)";
  const quotedImage = replyAttachments.find(isImageAttachment);
  // A reply stores a copy of the original's attachments. A copied key is never signed directly: the
  // server signs the original message's attachment, found by ID or by the same position.
  const quotedNeedsSigning = Boolean(quotedImage && needsSignedAttachmentUrl(quotedImage));
  const {
    observe: observeQuoted,
    linkFor: quotedLinkFor,
    refresh: refreshQuoted,
  } = useSignedAttachmentLinks(message.reply?.original_message_id || undefined, quotedNeedsSigning);
  const quotedImageUrl = !quotedImage
    ? ""
    : quotedNeedsSigning
      ? quotedLinkFor(quotedImage, replyAttachments.indexOf(quotedImage))?.url || ""
      : getAttachmentUrl(quotedImage, process.env.NEXT_PUBLIC_S3_BASE_URL);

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
          &#128226; {message.content}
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
          <Avatar
            src={customerAvatar}
            name="Customer"
            size={32}
            className="border border-white/10 shadow-sm"
            fallback={
              <div className="h-8 w-8 shrink-0 rounded-full border border-white/10 bg-slate-800 flex items-center justify-center text-xs font-bold text-slate-200 shadow-sm">
                {"\u{1F464}"}
              </div>
            }
          />
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      {isBot &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-indigo-500/40 bg-indigo-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            &#129302;
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      <div
        className={[
          "group relative flex flex-col min-w-0 rounded-2xl shadow-sm transition-all duration-200",
          isHtmlEmail ? "max-w-[min(85%,680px)]" : "max-w-[min(76%,560px)]",
          showSenderHeader ? "px-4 py-3.5" : "px-4 py-2.5",
          isHighlighted
            ? "ring-2 ring-blue-400 text-white scale-[1.02] z-20"
            : isInternal
              ? "bg-amber-950/35 border border-amber-500/30 text-amber-100 rounded-br-sm"
              : isCustomer
                ? "bg-[#1E2534] border border-white/[0.07] text-slate-100 rounded-bl-sm"
                : isBot
                  ? "bg-[#1A1F36] border border-indigo-400/25 text-indigo-50 rounded-br-sm"
                  : "bg-blue-600/90 border border-blue-400/25 text-white rounded-br-sm",
        ].join(" ")}
      >
        {(onToggleReaction || onReplyMessage) && (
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
              <span>&#8617;</span>
              <span>Reply</span>
            </button>
          )}
        </div>
        )}

        {showSenderHeader && (
          <div className="flex items-center justify-between gap-2 pb-1.5 border-b border-white/5 mb-2">
            <div className="flex items-center gap-1.5">
              <span className="text-[11px] font-bold tracking-tight">
                {resolvedSenderName}
              </span>
              {!hideDuplicateRoleBadge && (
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
                  {isInternal ? "🔒 INTERNAL NOTE" : isCustomer ? "CUSTOMER" : isBot ? "AI BOT" : "AGENT"}
                </span>
              )}
            </div>
          </div>
        )}

        {isInternal && !showSenderHeader && (
          <div className="mb-1 flex items-center gap-1 text-[10px] font-bold text-amber-300">
            <span>&#128274;</span>
            <span>INTERNAL NOTE</span>
          </div>
        )}



        {hasReplyPreview && message.reply && (
          <div
            onClick={() =>
              message.reply?.original_message_id &&
              onSelectQuotedMessage?.(message.reply.original_message_id)
            }
            ref={observeQuoted}
            title="Click to scroll to the original message"
            className="mb-2.5 p-2.5 rounded-xl bg-indigo-500/10 hover:bg-indigo-500/20 border border-indigo-500/30 text-xs shadow-inner cursor-pointer transition-all duration-200 group/quote active:scale-[0.98]"
          >
            <div className="font-bold text-[11px] text-indigo-300 mb-0.5 flex items-center justify-between gap-1">
              <span>{message.reply.sender_name || "Original message"}</span>
            </div>
            {quotedImageUrl ? (
              <div className="mt-1 flex items-center gap-2">
                <img
                  src={quotedImageUrl}
                  alt={displayAttachmentName(quotedImage) || "Quoted attachment"}
                  referrerPolicy={quotedNeedsSigning ? "no-referrer" : undefined}
                  onError={quotedNeedsSigning ? refreshQuoted : undefined}
                  className="h-12 w-12 rounded-lg object-cover border border-white/10 bg-black/30"
                />
                <div className="min-w-0 text-[11px] text-slate-300/90 leading-snug">
                  <div className="truncate font-semibold not-italic">{replyPreview}</div>
                  {displayAttachmentName(quotedImage) && (
                    <div className="truncate text-[10px] opacity-70">{displayAttachmentName(quotedImage)}</div>
                  )}
                </div>
              </div>
            ) : (
              <div className="text-[11px] text-slate-300/90 italic truncate leading-snug">
                &quot;{replyPreview}&quot;
              </div>
            )}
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
                  className="px-3 py-1 text-[11px] font-semibold text-blue-200 bg-[#11151E]/95 hover:bg-blue-600 hover:text-white rounded-full shadow-lg border border-blue-400/35 backdrop-blur-sm transition cursor-pointer active:scale-95 flex items-center gap-1"
                >
                  <span>Show more</span>
                </button>
              </div>
            )}

            {isLongMessage && isExpanded && (
              <div className="mt-2 pt-1 border-t border-white/10 flex justify-end">
                <button
                  onClick={() => setIsExpanded(false)}
                  className="text-[11px] font-semibold text-sky-300 hover:text-white hover:underline cursor-pointer flex items-center gap-1"
                >
                  <span>&#9650;</span>
                  <span>Show less</span>
                </button>
              </div>
            )}
          </div>
        )}

        <MessageAttachmentsRenderer message={message} />
        <KnowledgeMediaRenderer message={message} />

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
                    <span>{g.count} reacted:</span>
                  </div>
                  <div className="flex flex-col gap-1.5 max-h-36 overflow-y-auto pr-1">
                    {g.users.map((u, i) => (
                      <div key={i} className="flex items-center gap-2">
                        <Avatar src={u.avatar} name={u.name} size={20} className="border border-white/20" />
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
          <span>{formatTimestamp(resolveMessageTimestamp(message.sent_at, message.created_at))}</span>
          {message.localImageSend && message.localImageSend.phase !== "saved" ? (
            <span role="status" className="text-slate-200">
              {{
                uploading: "Uploading images…",
                saving: "Confirming message…",
                upload_failed: "Images not sent",
                unconfirmed: "Send not confirmed — check before retrying",
              }[message.localImageSend.phase]}
            </span>
          ) : (isAgent || message.direction === "OUTBOUND") && (
            <DeliveryStatusBadge status={message.delivery_status} />
          )}
        </div>
      </div>

      {isAgent &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-sky-400/30 bg-sky-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            &#127911;
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}
    </div>
  );
}
