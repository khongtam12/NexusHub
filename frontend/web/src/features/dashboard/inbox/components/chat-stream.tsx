"use client";

import { RefObject } from "react";
import { Message } from "@/services/message.service";
import { ConversationDetailItem } from "@/services/conversation.service";
import { MessageBubble } from "./message-bubble";

interface ChatStreamProps {
  selectedCard: string;
  selectedConversation: ConversationDetailItem | null;
  messages: Message[];
  isLoadingMessages: boolean;
  replyText: string;
  onChangeReplyText: (text: string) => void;
  onSendMessage: () => void;
  messagesEndRef: RefObject<HTMLDivElement | null>;
  formatTimestamp: (isoString?: string) => string;
}

export function ChatStream({
  selectedCard,
  selectedConversation,
  messages,
  isLoadingMessages,
  replyText,
  onChangeReplyText,
  onSendMessage,
  messagesEndRef,
  formatTimestamp,
}: ChatStreamProps) {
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

      <div className="flex-1 p-6 overflow-y-auto space-y-4 no-scrollbar">
        {isLoadingMessages ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            <span className="animate-spin mr-2">⏳</span> Đang tải tin nhắn...
          </div>
        ) : messages.length === 0 ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            Chưa có tin nhắn nào trong cuộc hội thoại này.
          </div>
        ) : (
          messages.map((msg) => (
            <MessageBubble key={msg.id} message={msg} formatTimestamp={formatTimestamp} />
          ))
        )}

        <div ref={messagesEndRef} />
      </div>

      <div className="border-t border-white/5 p-4 bg-[#11141c] shrink-0">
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
              onSendMessage();
            }
          }}
          placeholder="Nhập câu trả lời cho khách hàng... (Nhấn Enter để gửi)"
          className="w-full min-h-[4.5rem] rounded-xl bg-[#0b0e14] border border-white/5 p-3 text-xs placeholder-slate-600 outline-none focus:border-white/10 resize-none text-white leading-relaxed"
        />

        <div className="flex justify-between items-center mt-2.5">
          <div className="flex gap-3 text-slate-400 text-sm">
            <button className="hover:text-white transition" title="Attach file">
              📎
            </button>
            <button className="hover:text-white transition" title="Emoji">
              🙂
            </button>
            <button className="hover:text-white transition" title="Quick replies">
              💡
            </button>
          </div>

          <button
            onClick={onSendMessage}
            disabled={!replyText.trim()}
            className={[
              "rounded-full px-5 py-2 text-xs font-bold shadow-md transition flex items-center gap-1.5",
              replyText.trim()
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
