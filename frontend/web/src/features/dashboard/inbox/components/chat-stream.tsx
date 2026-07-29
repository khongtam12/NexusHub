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

  return (
    <section className="flex flex-col bg-[#141822] overflow-hidden">
      <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2">
            <span className="font-semibold text-sm capitalize">
              {selectedConversation?.contactName || selectedCard} Conversation
            </span>
            <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
          </div>
          <span className="text-[10px] bg-sky-500/10 border border-sky-500/20 text-sky-400 px-2 py-0.5 rounded-full font-medium">
            Live Thread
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
          messages.map((msg) => (
            <MessageBubble
              key={msg.id}
              message={msg}
              formatTimestamp={formatTimestamp}
              onOpenImageModal={onOpenImageModal}
              onToggleReaction={onToggleReaction}
              currentUserId={currentUserId}
            />
          ))
        )}

        <div ref={messagesEndRef} />
      </div>

      <div className="border-t border-white/5 p-4 bg-[#11141c] shrink-0 relative">
        {/* Hidden Multiple File Input */}
        <input
          type="file"
          ref={fileInputRef}
          onChange={handleFileChange}
          className="hidden"
          multiple
          accept="image/*,.pdf,.doc,.docx,.png,.jpg,.jpeg,.gif"
        />

        {/* Selected Files Preview Badges */}
        {currentFiles.length > 0 && (
          <div className="flex flex-wrap gap-2 mb-2 max-h-28 overflow-y-auto no-scrollbar">
            {currentFiles.map((file, idx) => (
              <div
                key={`${file.name}-${idx}`}
                className="flex items-center justify-between gap-2 px-3 py-1.5 rounded-lg bg-sky-500/10 border border-sky-500/20 text-xs text-sky-300 max-w-xs truncate"
              >
                <div className="flex items-center gap-1.5 truncate">
                  <span>📎</span>
                  <span className="truncate font-medium">{file.name}</span>
                  <span className="text-[10px] text-slate-400">
                    ({(file.size / 1024).toFixed(1)} KB)
                  </span>
                </div>
                <button
                  onClick={() => handleRemoveFile(idx)}
                  className="text-slate-400 hover:text-red-400 font-bold px-1"
                  title="Gỡ file này"
                >
                  ✕
                </button>
              </div>
            ))}
          </div>
        )}

        <div className="flex items-center justify-between pb-2 text-[11px] text-slate-400">
          <div className="flex items-center gap-2 font-semibold">
            <span className="text-sky-400">⚡ Send Reply</span>
            <span>Press Enter or Click Send to dispatch</span>
          </div>
          <span className="text-[10px] text-slate-500">Connected to Message Service Go backend</span>
        </div>

        <textarea
          value={replyText}
          onChange={(e) => onChangeReplyText(e.target.value)}
          onKeyDown={(e) => {
            if (e.key === "Enter" && !e.shiftKey) {
              e.preventDefault();
              handleSend();
            }
          }}
          placeholder="Nhập câu trả lời cho khách hàng... (Nhấn Enter để gửi)"
          className="w-full min-h-[4.5rem] rounded-xl bg-[#0b0e14] border border-white/5 p-3 text-xs placeholder-slate-600 outline-none focus:border-white/10 resize-none text-white leading-relaxed"
        />

        {/* Popovers for Emojis and Quick Replies */}
        <div
          className={`absolute bottom-16 left-4 z-20 shadow-2xl rounded-2xl overflow-hidden border border-white/10 ${
            showEmojiPicker ? "block" : "hidden"
          }`}
        >
          <EmojiPicker
            theme={Theme.DARK}
            emojiStyle={EmojiStyle.NATIVE}
            searchPlaceHolder="Tìm kiếm emoji..."
            width={320}
            height={400}
            onEmojiClick={(emojiData: EmojiClickData) => {
              handleSelectEmoji(emojiData.emoji);
            }}
          />
        </div>

        {showQuickReplies && (
          <div className="absolute bottom-16 left-12 z-20 bg-[#1a1f2c] border border-white/10 rounded-xl p-3 shadow-xl w-72">
            <div className="text-[11px] text-slate-400 font-semibold mb-2 flex justify-between items-center">
              <span>Câu trả lời nhanh</span>
              <button
                onClick={() => setShowQuickReplies(false)}
                className="hover:text-white"
              >
                ✕
              </button>
            </div>
            <div className="space-y-1.5 max-h-48 overflow-y-auto no-scrollbar">
              {QUICK_REPLIES.map((reply, idx) => (
                <button
                  key={idx}
                  onClick={() => handleSelectQuickReply(reply)}
                  className="w-full text-left text-xs text-slate-300 hover:text-white hover:bg-white/5 p-2 rounded-lg transition border border-transparent hover:border-white/5"
                >
                  {reply}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="flex justify-between items-center mt-2.5">
          <div className="flex gap-3 text-slate-400 text-sm">
            <button
              onClick={() => fileInputRef.current?.click()}
              className="hover:text-white transition p-1 rounded hover:bg-white/5 flex items-center gap-1 text-xs"
              title="Attach files / Chọn nhiều file"
            >
              <span>📎</span>
              <span className="text-[11px]">Đính kèm file</span>
            </button>
            <button
              onClick={() => {
                setShowEmojiPicker(!showEmojiPicker);
                setShowQuickReplies(false);
              }}
              className="hover:text-white transition p-1 rounded hover:bg-white/5"
              title="Emoji / Biểu tượng cảm xúc"
            >
              🙂
            </button>
            <button
              onClick={() => {
                setShowQuickReplies(!showQuickReplies);
                setShowEmojiPicker(false);
              }}
              className="hover:text-white transition p-1 rounded hover:bg-white/5"
              title="Quick replies / Câu trả lời nhanh"
            >
              💡
            </button>
          </div>

          <button
            onClick={handleSend}
            disabled={!replyText.trim() && currentFiles.length === 0}
            className={[
              "rounded-full px-5 py-2 text-xs font-bold shadow-md transition flex items-center gap-1.5",
              replyText.trim() || currentFiles.length > 0
                ? "bg-[#2ea2f8] text-white hover:bg-sky-400 active:scale-95"
                : "bg-white/5 text-slate-500 cursor-not-allowed",
            ].join(" ")}
          >
            <span>Gửi tin nhắn</span>
            <span>➔</span>
          </button>
        </div>
      </div>
    </section>
  );
}

