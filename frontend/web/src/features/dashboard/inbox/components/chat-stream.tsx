"use client";

import { RefObject, useRef, useState } from "react";
import dynamic from "next/dynamic";
import { Theme, EmojiStyle, EmojiClickData } from "emoji-picker-react";
import { Message } from "@/services/message.service";
import { ConversationDetailItem } from "@/services/conversation.service";
import { MessageBubble } from "./message-bubble";

const EmojiPicker = dynamic(() => import("emoji-picker-react"), {
  ssr: false,
  loading: () => (
    <div className="flex items-center justify-center h-64 w-80 bg-[#1a1f2c] border border-white/10 rounded-2xl text-xs text-slate-400 shadow-2xl">
      <span className="animate-spin mr-2">⏳</span> Đang tải bộ emoji...
    </div>
  ),
});

interface ChatStreamProps {
  selectedCard: string;
  selectedConvId: string;
  selectedConversation: ConversationDetailItem | null;
  messages: Message[];
  isLoadingMessages: boolean;
  isLoadingMore?: boolean;
  hasMore?: boolean;
  replyText: string;
  onChangeReplyText: (text: string) => void;
  onSendMessage: (files?: File[]) => void;
  messagesEndRef: RefObject<HTMLDivElement | null>;
  scrollContainerRef?: RefObject<HTMLDivElement | null>;
  topSentinelRef?: RefObject<HTMLDivElement | null>;
  formatTimestamp: (isoString?: string) => string;
  selectedFiles?: File[];
  onSelectFiles?: (files: File[]) => void;
  onOpenImageModal?: (imageId: string) => void;
  onToggleReaction?: (messageId: string, emoji: string) => void;
  onReplyMessage?: (message: Message) => void;
  onSelectQuotedMessage?: (originalMessageId: string) => void;
  highlightedMessageId?: string | null;
  replyingToMessage?: Message | null;
  onCancelReply?: () => void;
  currentUserId?: string;
}

const QUICK_REPLIES = [
  "Xin chào! Mình có thể giúp gì cho bạn?",
  "Dạ, bạn cho mình xin thêm thông tin được không ạ?",
  "Cảm ơn bạn đã liên hệ! Chúng mình sẽ kiểm tra và phản hồi ngay.",
  "Vấn đề này đã được ghi nhận và đang tiến hành xử lý ạ.",
];

export function ChatStream({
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
  onOpenImageModal,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
  highlightedMessageId,
  replyingToMessage,
  onCancelReply,
  currentUserId,
}: ChatStreamProps) {
  const [internalFiles, setInternalFiles] = useState<File[]>([]);
  const [showEmojiPicker, setShowEmojiPicker] = useState(false);
  const [showQuickReplies, setShowQuickReplies] = useState(false);

  const fileInputRef = useRef<HTMLInputElement | null>(null);

  const currentFiles = externalSelectedFiles !== undefined ? externalSelectedFiles : internalFiles;
  const setCurrentFiles = (files: File[] | ((prev: File[]) => File[])) => {
    if (externalOnSelectFiles) {
      const nextFiles = typeof files === "function" ? files(externalSelectedFiles || []) : files;
      externalOnSelectFiles(nextFiles);
    } else {
      setInternalFiles(files);
    }
  };

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      const newFiles = Array.from(e.target.files);
      setCurrentFiles((prev) => [...prev, ...newFiles]);
    }
  };

  const handlePaste = (e: React.ClipboardEvent) => {
    const items = e.clipboardData?.items;
    if (!items) return;

    const pastedFiles: File[] = [];
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (item.type && item.type.startsWith("image/")) {
        const file = item.getAsFile();
        if (file) {
          const ext = item.type.split("/")[1] || "png";
          const renamedFile = new File([file], `screenshot_${Date.now()}.${ext}`, { type: item.type });
          pastedFiles.push(renamedFile);
        }
      }
    }

    if (pastedFiles.length > 0) {
      e.preventDefault();
      setCurrentFiles((prev) => [...prev, ...pastedFiles]);
    }
  };

  const handleRemoveFile = (index: number) => {
    setCurrentFiles((prev) => prev.filter((_, i) => i !== index));
  };

  const handleSelectEmoji = (emoji: string) => {
    onChangeReplyText(replyText + emoji);
    setShowEmojiPicker(false);
  };

  const handleSelectQuickReply = (text: string) => {
    onChangeReplyText(text);
    setShowQuickReplies(false);
  };

  const handleSend = () => {
    onSendMessage(currentFiles);
    setCurrentFiles([]);
    setShowEmojiPicker(false);
    setShowQuickReplies(false);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  };

  const channelType = selectedConversation?.channelType || selectedCard;
  const normalizedChannel = (channelType || "messenger").toLowerCase();

  let channelIcon = "💬";
  let channelLabel = "Messenger";
  let channelStyle = "bg-sky-500/15 text-sky-400 border-sky-500/20";

  if (normalizedChannel === "email") {
    channelIcon = "✉️"; channelLabel = "Email"; channelStyle = "bg-indigo-500/15 text-indigo-400 border-indigo-500/20";
  } else if (normalizedChannel === "whatsapp") {
    channelIcon = "📞"; channelLabel = "WhatsApp"; channelStyle = "bg-emerald-500/15 text-emerald-400 border-emerald-500/20";
  } else if (normalizedChannel === "phone" || normalizedChannel === "sms") {
    channelIcon = "☎️"; channelLabel = "Phone/SMS"; channelStyle = "bg-rose-500/15 text-rose-400 border-rose-500/20";
  } else if (normalizedChannel.includes("zalo")) {
    channelIcon = "📱"; channelLabel = "Zalo"; channelStyle = "bg-blue-500/15 text-blue-400 border-blue-500/20";
  } else if (normalizedChannel.includes("widget") || normalizedChannel.includes("web")) {
    channelIcon = "🌐"; channelLabel = "Web Widget"; channelStyle = "bg-teal-500/15 text-teal-400 border-teal-500/20";
  }

  if (!selectedConvId) {
    return (
      <section className="flex flex-col bg-[#141822] overflow-hidden">
        <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
          <div className="flex items-center gap-3">
            <div className="flex items-center gap-2">
              <span className="font-semibold text-sm capitalize">Chưa chọn cuộc trò chuyện</span>
            </div>
          </div>
        </div>

        <div className="flex flex-1 items-center justify-center px-6">
          <div className="max-w-md    px-6 py-8 text-center">

            <h3 className="text-base font-semibold text-white">Chọn một cuộc trò chuyện</h3>
            <p className="mt-2 text-xs leading-5 text-slate-400">
              Để bắt đầu đọc và trả lời tin nhắn, hãy chọn một hội thoại từ danh sách bên trái.
            </p>
          </div>
        </div>
      </section>
    );
  }

  return (
    <section className="flex flex-col bg-[#141822] overflow-hidden">
      <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2">
            <span className="font-semibold text-sm capitalize">
              {selectedConversation?.contactName || selectedCard}
            </span>
            <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
          </div>

          <span className={`text-[11px] px-2.5 py-0.5 rounded-full font-medium flex items-center gap-1.5 border ${channelStyle}`}>
            <span>{channelIcon}</span>
            <span>{channelLabel}</span>
            {selectedConversation?.inboxName && (
              <span className="opacity-80 font-normal">• 🏢 {selectedConversation.inboxName}</span>
            )}
          </span>
        </div>

        <div className="flex items-center gap-2">
          <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">
            📊
          </button>
          <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">
            ⋮
          </button>

          <button
            onClick={() => alert("Closing session")}
            className="ml-2 rounded-lg bg-white px-3.5 py-1 text-xs font-bold text-slate-900 shadow-sm transition hover:bg-slate-200"
          >
            Close Chat
          </button>
        </div>
      </div>

      <div
        ref={scrollContainerRef}
        className="flex-1 p-6 overflow-y-auto space-y-4 no-scrollbar"
      >
        {/* Sentinel ở đầu: IntersectionObserver sẽ theo dõi div này */}
        <div ref={topSentinelRef} className="h-1" />

        {/* Loading more indicator */}
        {isLoadingMore && (
          <div className="flex items-center justify-center py-2 text-xs text-slate-500">
            <span className="animate-spin mr-2">&#8987;</span> Đang tải thêm tin nhắn...
          </div>
        )}

        {/* "Bạn đã xem hết" khi không còn tin nhắn cũ hơn */}
        {!isLoadingMore && !hasMore && messages.length > 0 && (
          <div className="flex items-center justify-center py-2 text-[10px] text-slate-600">
            ―― Đầu cuộc hội thoại ――
          </div>
        )}

        {isLoadingMessages ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            <span className="animate-spin mr-2">&#8987;</span> Đang tải tin nhắn...
          </div>
        ) : messages.length === 0 ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            Chưa có tin nhắn nào trong cuộc hội thoại này.
          </div>
        ) : (
          messages.map((msg, index) => {
            const prevMsg = index > 0 ? messages[index - 1] : null;
            const nextMsg = index < messages.length - 1 ? messages[index + 1] : null;

            // Hàm kiểm tra 2 tin nhắn có thực sự cùng người gửi hay không
            const isSameSender = (m1: Message | null, m2: Message | null) => {
              if (!m1 || !m2) return false;
              if (m1.direction !== m2.direction) return false;
              if (m1.sender_type !== m2.sender_type) return false;
              if (m1.sender_id && m2.sender_id && m1.sender_id !== m2.sender_id) return false;
              return true;
            };

            const isSameSenderAsPrev = isSameSender(prevMsg, msg);
            const isSameSenderAsNext = isSameSender(msg, nextMsg);

            // Chỉ hiện Header (Tên & Badge) ở tin nhắn ĐẦU TIÊN của nhóm tin nhắn liên tiếp
            const showSenderHeader = !isSameSenderAsPrev;

            // Chỉ hiện Avatar ở tin nhắn CUỐI CÙNG của nhóm tin nhắn liên tiếp
            const showAvatar = !isSameSenderAsNext;

            return (
              <MessageBubble
                key={msg.id}
                message={msg}
                showSenderHeader={showSenderHeader}
                showAvatar={showAvatar}
                contactAvatarUrl={selectedConversation?.contactAvatarUrl}
                formatTimestamp={formatTimestamp}
                onOpenImageModal={onOpenImageModal}
                onToggleReaction={onToggleReaction}
                onReplyMessage={onReplyMessage}
                onSelectQuotedMessage={onSelectQuotedMessage}
                isHighlighted={msg.id === highlightedMessageId}
                currentUserId={currentUserId}
              />
            );
          })
        )}

        <div ref={messagesEndRef} />
      </div>

      <div className="border-t border-white/5 p-3 bg-[#0d1017] shrink-0 relative">
        {/* Active Reply Preview Banner */}
        {replyingToMessage && (
          <div className="flex items-center justify-between p-2 mb-2 rounded-xl bg-[#1c2230] border border-indigo-500/30 text-xs text-white shadow-lg animate-in fade-in duration-150">
            <div className="flex flex-col truncate pr-2">
              <div className="flex items-center gap-1.5 text-[11px] font-bold text-indigo-300">
                <span>💬</span>
                <span>Đang trả lời {replyingToMessage.sender_name || "khách hàng"}</span>
              </div>
              <div className="truncate text-slate-300/90 italic text-[11px] mt-0.5">
                "{replyingToMessage.content}"
              </div>
            </div>
            <button
              onClick={onCancelReply}
              className="h-5 w-5 shrink-0 rounded-full hover:bg-white/10 text-slate-400 hover:text-white flex items-center justify-center font-bold text-xs transition cursor-pointer"
              title="Hủy trả lời"
            >
              ✕
            </button>
          </div>
        )}

        {/* Hidden Multiple File Input */}
        <input
          type="file"
          ref={fileInputRef}
          onChange={handleFileChange}
          className="hidden"
          multiple
          accept="image/*,.pdf,.doc,.docx,.png,.jpg,.jpeg,.gif"
        />

        {/* Popovers for Emojis and Quick Replies */}
        <div
          className={`absolute bottom-14 left-3 z-30 shadow-2xl rounded-2xl overflow-hidden border border-white/10 ${showEmojiPicker ? "block" : "hidden"
            }`}
        >
          <EmojiPicker
            theme={Theme.DARK}
            emojiStyle={EmojiStyle.NATIVE}
            searchPlaceHolder="Tìm kiếm emoji..."
            width={320}
            height={380}
            onEmojiClick={(emojiData: EmojiClickData) => {
              handleSelectEmoji(emojiData.emoji);
            }}
          />
        </div>

        {showQuickReplies && (
          <div className="absolute bottom-14 left-10 z-30 bg-[#1a1f2c] border border-white/10 rounded-xl p-2.5 shadow-2xl w-72">
            <div className="text-[11px] text-slate-400 font-semibold mb-2 flex justify-between items-center px-1">
              <span>Câu trả lời nhanh</span>
              <button
                onClick={() => setShowQuickReplies(false)}
                className="hover:text-white font-bold"
              >
                ✕
              </button>
            </div>
            <div className="space-y-1 max-h-48 overflow-y-auto no-scrollbar">
              {QUICK_REPLIES.map((reply, idx) => (
                <button
                  key={idx}
                  onClick={() => handleSelectQuickReply(reply)}
                  className="w-full text-left text-xs text-slate-300 hover:text-white hover:bg-white/10 p-2 rounded-lg transition border border-transparent hover:border-white/5 truncate"
                >
                  {reply}
                </button>
              ))}
            </div>
          </div>
        )}

        {/* Sleek Compact Input Card */}
        <div className="flex flex-col rounded-xl bg-[#151923] border border-white/10 focus-within:border-sky-500/50 focus-within:ring-1 focus-within:ring-sky-500/30 transition-all duration-200 p-2 shadow-inner">
          {/* Selected Files Preview Badges (Compact Chips) */}
          {currentFiles.length > 0 && (
            <div className="flex flex-wrap gap-1.5 mb-2 pb-1.5 border-b border-white/5 max-h-24 overflow-y-auto no-scrollbar">
              {currentFiles.map((file, idx) => (
                <div
                  key={`${file.name}-${idx}`}
                  className="flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-sky-500/15 border border-sky-500/30 text-[11px] text-sky-300 max-w-xs truncate"
                >
                  <span className="text-xs">📎</span>
                  <span className="truncate font-medium">{file.name}</span>
                  <span className="text-[9px] text-slate-400">
                    ({(file.size / 1024).toFixed(0)}KB)
                  </span>
                  <button
                    onClick={() => handleRemoveFile(idx)}
                    className="text-slate-400 hover:text-red-400 font-bold ml-1"
                    title="Gỡ file"
                  >
                    ✕
                  </button>
                </div>
              ))}
            </div>
          )}

          {/* Text Area Input */}
          <textarea
            value={replyText}
            onChange={(e) => onChangeReplyText(e.target.value)}
            onKeyDown={(e) => {
              if (e.key === "Enter" && !e.shiftKey) {
                e.preventDefault();
                handleSend();
              }
            }}
            onPaste={handlePaste}
            placeholder="Nhập câu trả lời... (Nhấn Enter để gửi)"
            rows={2}
            className="w-full bg-transparent p-1 text-xs placeholder-slate-500 outline-none resize-none text-white leading-relaxed no-scrollbar"
          />

          {/* Bottom Toolbar & Action Buttons */}
          <div className="flex justify-between items-center pt-1 mt-1 border-t border-white/5">
            <div className="flex items-center gap-1">
              <button
                onClick={() => fileInputRef.current?.click()}
                className="flex items-center gap-1 px-2 py-1 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 text-xs transition cursor-pointer"
                title="Đính kèm tệp tin"
              >
                <span>📎</span>
                <span className="text-[11px] font-medium hidden sm:inline">Đính kèm</span>
              </button>

              <button
                onClick={() => {
                  setShowEmojiPicker(!showEmojiPicker);
                  setShowQuickReplies(false);
                }}
                className="h-7 w-7 rounded-lg text-slate-400 hover:text-yellow-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
                title="Emoji"
              >
                🙂
              </button>

              <button
                onClick={() => {
                  setShowQuickReplies(!showQuickReplies);
                  setShowEmojiPicker(false);
                }}
                className="h-7 w-7 rounded-lg text-slate-400 hover:text-sky-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
                title="Câu trả lời nhanh"
              >
                💡
              </button>
            </div>

            <button
              onClick={handleSend}
              disabled={!replyText.trim() && currentFiles.length === 0}
              className={[
                "h-7 px-3.5 rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer active:scale-95 shadow-sm",
                replyText.trim() || currentFiles.length > 0
                  ? "bg-sky-500 text-white hover:bg-sky-400 shadow-sky-500/20"
                  : "bg-white/5 text-slate-500 cursor-not-allowed",
              ].join(" ")}
            >
              <span>Gửi</span>
              <span className="text-[10px]">➔</span>
            </button>
          </div>
        </div>
      </div>
    </section>
  );
}

