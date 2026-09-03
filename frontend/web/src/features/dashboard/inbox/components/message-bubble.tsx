import { useMemo, useState } from "react";
import {
  Message,
  Attachment,
  getReactionUserName,
  getReactionUserAvatar,
} from "@/services/message.service";
import { DeliveryStatusBadge } from "./delivery-status-badge";
import { ImageModal } from "./image-modal";

interface MessageBubbleProps {
  message: Message;
  formatTimestamp: (isoString?: string) => string;
  onOpenImageModal?: (imageId: string) => void;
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
    /^📷 \[\d* ?hìn[h|g] ảnh\]$/i.test(trimmed) ||
    /^📎 \[Tệp.*\]$/i.test(trimmed) ||
    /^\[Đính kèm \d+ file.*\]$/i.test(trimmed) ||
    /^\[File đính kèm.*\]$/i.test(trimmed)
  );
};

export function MessageBubble({
  message,
  formatTimestamp,
  onOpenImageModal,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
  isHighlighted = false,
  showSenderHeader = true,
  showAvatar = true,
  currentUserId,
  contactAvatarUrl,
}: MessageBubbleProps) {
  const [isModalOpen, setIsModalOpen] = useState(false);
  const [selectedImgIndex, setSelectedImgIndex] = useState(0);
  const [isExpanded, setIsExpanded] = useState(false);

  const isSystem = message.sender_type === "SYSTEM" || message.message_type === "SYSTEM";
  const isCustomer = !isSystem && (message.sender_type === "CUSTOMER" || message.direction === "INBOUND");
  const isBot = !isSystem && message.sender_type === "BOT";
  const isAgent = !isSystem && !isBot && (message.sender_type === "AGENT" || message.direction === "OUTBOUND");
  const isInternal = !isSystem && (message.direction === "INTERNAL" || message.is_internal);


  const customerAvatar = message.sender_avatar || contactAvatarUrl;

  const hasAttachments = message.attachments && message.attachments.length > 0;
  const shouldShowContent =
    message.content &&
    message.content.trim() !== "" &&
    (!hasAttachments || !isSystemFilePreview(message.content));

  const isLongMessage = !!(message.content && message.content.length > 400);
  // Group reactions by Emoji type (kèm thông tin Tên & Avatar người thả)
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

  const handleImageClick = (e: React.MouseEvent, index: number, attId?: string) => {
    e.preventDefault();
    if (onOpenImageModal && attId) {
      onOpenImageModal(attId);
    } else {
      setSelectedImgIndex(index);
      setIsModalOpen(true);
    }
  };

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
      {/* Customer Avatar */}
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

      {/* Bot Avatar */}
      {isBot &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-indigo-500/40 bg-indigo-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            🤖
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      {/* Chat Bubble Card */}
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
        {/* Hover Quick Action Bar (Reaction + Reply) */}
        <div className="absolute -top-3.5 right-3 hidden group-hover:flex items-center gap-1 bg-[#202028] border border-white/15 p-1 rounded-full shadow-2xl z-20 animate-in fade-in duration-150">
          {onToggleReaction &&
            QUICK_EMOJIS.map((emoji) => (
              <button
                key={emoji}
                onClick={() => onToggleReaction(message.id, emoji)}
                className="h-6 w-6 rounded-full hover:bg-white/15 flex items-center justify-center text-xs transition transform hover:scale-125 cursor-pointer"
                title={`Thả cảm xúc ${emoji}`}
              >
                {emoji}
              </button>
            ))}
          {onReplyMessage && (
            <button
              onClick={() => onReplyMessage(message)}
              className="h-6 px-2 rounded-full hover:bg-sky-500/30 text-sky-300 flex items-center gap-1 text-[11px] font-semibold transition cursor-pointer border-l border-white/10"
              title="Trả lời tin nhắn này"
            >
              <span>↩</span>
              <span>Reply</span>
            </button>
          )}
        </div>

        {/* Message Header Info (Chỉ hiển thị ở tin nhắn đầu tiên trong chuỗi tin nhắn liên tiếp) */}
        {showSenderHeader && (
          <div className="flex items-center justify-between gap-2 pb-1.5 border-b border-white/5 mb-2">
            <div className="flex items-center gap-1.5">
              <span className="text-[11px] font-bold tracking-tight">
                {message.sender_name || (isCustomer ? "Khách hàng" : isBot ? "Fin AI Bot" : "Agent")}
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
            <span>GHI CHÚ NỘI BỘ</span>
          </div>
        )}

        {/* 💬 Quoted Reply Box (Nếu tin nhắn này là tin nhắn trả lời) */}
        {message.reply && message.reply.content && (
          <div
            onClick={() =>
              message.reply?.original_message_id &&
              onSelectQuotedMessage?.(message.reply.original_message_id)
            }
            title="Nhấn để cuộn đến tin nhắn gốc"
            className="mb-2.5 p-2.5 rounded-xl bg-indigo-500/10 hover:bg-indigo-500/20 border border-indigo-500/30 text-xs shadow-inner cursor-pointer transition-all duration-200 group/quote active:scale-[0.98]"
          >
            <div className="font-bold text-[11px] text-indigo-300 mb-0.5 flex items-center justify-between gap-1">
              <span>{message.reply.sender_name || "Tin nhắn gốc"}</span>

            </div>
            <div className="text-[11px] text-slate-300/90 italic truncate leading-snug">
              "{message.reply.content}"
            </div>
          </div>
        )}

        {/* Content Body (Kèm cơ chế Xem thêm / Thu gọn nếu tin nhắn dài) */}
        {shouldShowContent && (
          <div className="relative">
            <div
              className={[
                "text-xs leading-relaxed whitespace-pre-wrap break-words font-normal transition-all duration-300",
                !isExpanded && isLongMessage ? "max-h-48 overflow-hidden" : "",
              ].join(" ")}
            >
              {message.content}
            </div>

            {/* Hiệu ứng Mờ Gradient + Nút "Xem thêm" khi chưa mở rộng */}
            {isLongMessage && !isExpanded && (
              <div className="absolute bottom-0 left-0 right-0 h-16 bg-gradient-to-t from-[#1c2230] via-[#1c2230]/90 to-transparent flex items-end justify-center pb-0.5 z-10">
                <button
                  onClick={() => setIsExpanded(true)}
                  className="px-3 py-1 text-[11px] font-bold text-sky-300 bg-[#121620] hover:bg-sky-500 hover:text-white rounded-full shadow-xl border border-sky-400/40 transition cursor-pointer active:scale-95 flex items-center gap-1"
                >
                  <span> Xem thêm</span>
                  {/* <span className="opacity-80 text-[10px]">({message.content.length} ký tự)</span> */}
                </button>
              </div>
            )}

            {/* Nút "Thu gọn" khi đã mở rộng */}
            {isLongMessage && isExpanded && (
              <div className="mt-2 pt-1 border-t border-white/10 flex justify-end">
                <button
                  onClick={() => setIsExpanded(false)}
                  className="text-[11px] font-semibold text-sky-300 hover:text-white hover:underline cursor-pointer flex items-center gap-1"
                >
                  <span>▲</span>
                  <span>Thu gọn</span>
                </button>
              </div>
            )}
          </div>
        )}

        {/* Attachments Section */}
        {message.attachments && message.attachments.length > 0 && (() => {
          const s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL;

          const getFileUrl = (att: (typeof message.attachments)[0]) =>
            att.file_url ||
            (att as unknown as Record<string, string>).fileUrl ||
            (att as unknown as Record<string, string>).url ||
            (att.storage_key ? `${s3BaseUrl}/${att.storage_key}` : "");

          const imageAttachments = message.attachments.filter(
            (att) =>
              att.mime_type?.startsWith("image/") ||
              /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || "")
          );

          const documentAttachments = message.attachments.filter(
            (att) =>
              !att.mime_type?.startsWith("image/") &&
              !/\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || "")
          );

          return (
            <div className="mt-2.5 pt-2 border-t border-white/10 space-y-2">
              {/* 🖼️ Ultra-Compact Image Gallery Grid */}
              {imageAttachments.length > 0 && (
                <div
                  className={[
                    "grid gap-1 rounded-lg overflow-hidden bg-black/30 p-1 border border-white/10 max-w-[200px]",
                    imageAttachments.length === 1 ? "grid-cols-1" : "grid-cols-2",
                  ].join(" ")}
                >
                  {imageAttachments.slice(0, 4).map((att, index) => {
                    const fileUrl = getFileUrl(att);
                    const isFourthAndMore = index === 3 && imageAttachments.length > 4;
                    const remainingCount = imageAttachments.length - 4;

                    return (
                      <a
                        key={att.id || index}
                        href={fileUrl || "#"}
                        onClick={(e) => handleImageClick(e, index, att.id || `${message.id}-${index}`)}
                        className={[
                          "relative group block overflow-hidden rounded bg-black/40 cursor-pointer",
                          imageAttachments.length === 1 ? "h-32 w-full" : "h-20 w-full",
                        ].join(" ")}
                      >
                        <img
                          src={fileUrl}
                          alt={att.file_name}
                          className="h-full w-full object-cover transition-transform duration-200 group-hover:scale-105"
                        />
                        {/* Overlay count for remaining images if > 4 */}
                        {isFourthAndMore ? (
                          <div className="absolute inset-0 bg-black/75 backdrop-blur-xs flex flex-col items-center justify-center text-white font-bold transition group-hover:bg-black/85">
                            <span className="text-sm">+{remainingCount + 1}</span>
                            <span className="text-[9px] opacity-80">xem tất cả</span>
                          </div>
                        ) : (
                          <div className="absolute inset-0 bg-black/0 group-hover:bg-black/20 transition-all flex items-end p-1">
                            <span className="text-[9px] text-white opacity-0 group-hover:opacity-100 truncate font-medium drop-shadow-md">
                              {att.file_name}
                            </span>
                          </div>
                        )}
                      </a>
                    );
                  })}
                </div>
              )}

              {/* 📄 Document Files List */}
              {documentAttachments.length > 0 && (
                <div className="space-y-1.5">
                  {documentAttachments.map((att) => {
                    const fileUrl = getFileUrl(att);
                    return (
                      <div
                        key={att.id || att.file_name}
                        className="rounded-xl bg-black/30 p-2 text-xs border border-white/10 overflow-hidden"
                      >
                        <a
                          href={fileUrl || "#"}
                          target="_blank"
                          rel="noopener noreferrer"
                          className="flex items-center gap-2 hover:opacity-90 transition"
                        >
                          <span className="text-lg">📎</span>
                          <div className="flex-1 truncate">
                            <div className="font-semibold truncate">{att.file_name}</div>
                            <div className="text-[10px] opacity-70">
                              {(att.file_size_byte / 1024).toFixed(1)} KB
                            </div>
                          </div>
                          {fileUrl && fileUrl !== "#" && (
                            <span className="text-xs bg-white/10 px-2 py-1 rounded-md font-medium">
                              Mở ↗
                            </span>
                          )}
                        </a>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          );
        })()}

        {/* Reactions List Badges (kèm Rich Hover Tooltip Tên & Avatar) */}
        {reactionGroups.length > 0 && (
          <div className="flex flex-wrap items-center gap-1.5 mt-2 pt-1.5 border-t border-white/10">
            {reactionGroups.map((g) => (
              <div key={g.emoji} className="relative group/badge inline-block">
                {/* Pill Reaction Button */}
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

                {/* Rich Hover Tooltip (Hiển thị Tên + Avatar người thả) */}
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

        {/* Footer: Timestamp & Delivery Status */}
        <div className="flex items-center justify-end gap-2 mt-2 pt-1 border-t border-white/5 text-[10px] text-slate-300/80">
          <span>{formatTimestamp(message.sent_at)}</span>

          {(isAgent || message.direction === "OUTBOUND") && (
            <DeliveryStatusBadge status={message.delivery_status} />
          )}
        </div>
      </div>

      {/* Agent Avatar */}
      {isAgent &&
        (showAvatar ? (
          <div className="h-8 w-8 shrink-0 rounded-full border border-sky-400/30 bg-sky-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
            🎧
          </div>
        ) : (
          <div className="w-8 shrink-0" />
        ))}

      {/* Image Modal Lightbox */}
      {message.attachments && message.attachments.length > 0 && (() => {
        const s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL;
        const getFileUrl = (att: Attachment) =>
          att.file_url ||
          (att as unknown as Record<string, string>).fileUrl ||
          (att as unknown as Record<string, string>).url ||
          (att.storage_key ? `${s3BaseUrl}/${att.storage_key}` : "");

        const imageAttachments = message.attachments.filter(
          (att) =>
            att.mime_type?.startsWith("image/") ||
            /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || "")
        );

        return (
          <ImageModal
            isOpen={isModalOpen}
            images={imageAttachments.map((att) => ({
              url: getFileUrl(att),
              fileName: att.file_name,
            }))}
            currentIndex={selectedImgIndex}
            onClose={() => setIsModalOpen(false)}
            onSelectIndex={setSelectedImgIndex}
            senderName={message.sender_name || (isCustomer ? "Khách hàng" : isBot ? "Fin AI Bot" : "Agent")}
            sentAt={formatTimestamp(message.sent_at)}
          />
        );
      })()}
    </div>
  );
}
