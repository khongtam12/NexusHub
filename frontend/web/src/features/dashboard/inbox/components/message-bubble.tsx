"use client";

import { Message } from "@/services/message.service";
import { DeliveryStatusBadge } from "./delivery-status-badge";

interface MessageBubbleProps {
  message: Message;
  formatTimestamp: (isoString?: string) => string;
}

export function MessageBubble({ message, formatTimestamp }: MessageBubbleProps) {
  const isCustomer = message.sender_type === "CUSTOMER" || message.direction === "INBOUND";
  const isBot = message.sender_type === "BOT";
  const isAgent = message.sender_type === "AGENT" || message.direction === "OUTBOUND";

  return (
    <div
      className={[
        "flex items-end gap-3 w-full",
        isCustomer ? "justify-start" : "justify-end",
      ].join(" ")}
    >
      {/* Customer Avatar */}
      {isCustomer && (
        <div className="h-8 w-8 shrink-0 rounded-full border border-slate-700 bg-slate-800 overflow-hidden flex items-center justify-center text-xs font-bold text-slate-200">
          {message.sender_avatar ? (
            <img src={message.sender_avatar} alt="Customer" className="h-full w-full object-cover" />
          ) : (
            "👤"
          )}
        </div>
      )}

      {/* Bot Avatar */}
      {isBot && (
        <div className="h-8 w-8 shrink-0 rounded-full border border-indigo-500/40 bg-gradient-to-r from-indigo-600 to-purple-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
          🤖
        </div>
      )}

      {/* Chat Bubble Card */}
      <div
        className={[
          "flex flex-col max-w-[78%] rounded-2xl p-4 shadow-lg transition-all duration-200",
          isCustomer
            ? "bg-[#1c2230] border border-white/5 text-slate-100 rounded-bl-xs"
            : isBot
            ? "bg-gradient-to-br from-indigo-950/90 to-slate-900 border border-indigo-500/30 text-indigo-100 rounded-bl-xs"
            : "bg-gradient-to-r from-sky-600 to-blue-600 text-white rounded-br-xs",
        ].join(" ")}
      >
        {/* Message Header Info */}
        <div className="flex items-center justify-between gap-2 pb-1.5 border-b border-white/5 mb-2">
          <div className="flex items-center gap-1.5">
            <span className="text-[11px] font-bold tracking-tight">
              {message.sender_name || (isCustomer ? "Khách hàng" : isBot ? "Fin AI Bot" : "Agent")}
            </span>
            <span
              className={[
                "px-1.5 py-0.2 rounded text-[9px] font-extrabold uppercase tracking-wider",
                isCustomer
                  ? "bg-slate-700/60 text-slate-300 border border-slate-600/30"
                  : isBot
                  ? "bg-indigo-500/30 text-indigo-300 border border-indigo-400/30"
                  : "bg-white/20 text-white border border-white/20",
              ].join(" ")}
            >
              {isCustomer ? "CUSTOMER" : isBot ? "AI BOT" : "AGENT"}
            </span>
          </div>
        </div>

        {/* Content Body */}
        <div className="text-xs leading-relaxed whitespace-pre-wrap break-words font-normal">
          {message.content}
        </div>

        {/* Attachments */}
        {message.attachments && message.attachments.length > 0 && (
          <div className="mt-3 pt-2 border-t border-white/10 space-y-1.5">
            {message.attachments.map((att) => (
              <div
                key={att.id || att.file_name}
                className="flex items-center gap-2 rounded-xl bg-black/20 p-2 text-xs border border-white/10"
              >
                <span className="text-base">📎</span>
                <div className="flex-1 truncate">
                  <div className="font-semibold truncate">{att.file_name}</div>
                  <div className="text-[10px] opacity-70">
                    {(att.file_size_byte / 1024).toFixed(1)} KB
                  </div>
                </div>
              </div>
            ))}
          </div>
        )}

        {/* Footer: Timestamp & Delivery Status */}
        <div className="flex items-center justify-end gap-2 mt-2 pt-1.5 border-t border-white/5 text-[10px] text-slate-300/80">
          <span>{formatTimestamp(message.sent_at)}</span>

          {(isAgent || message.direction === "OUTBOUND") && (
            <DeliveryStatusBadge status={message.delivery_status} />
          )}
        </div>
      </div>

      {/* Agent Avatar */}
      {isAgent && (
        <div className="h-8 w-8 shrink-0 rounded-full border border-sky-400/30 bg-sky-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
          🎧
        </div>
      )}
    </div>
  );
}
