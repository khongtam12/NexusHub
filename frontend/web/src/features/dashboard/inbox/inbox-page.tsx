"use client";

import { useState, useEffect, useRef } from "react";
import {
  messageService,
  Message,
  DeliveryStatus,
  SenderType,
} from "@/services/message.service";

type CardChannel = "messenger" | "email" | "whatsapp" | "phone";

function formatTimestamp(isoString?: string) {
  if (!isoString) return "";
  const date = new Date(isoString);
  if (isNaN(date.getTime())) return isoString;
  const hours = date.getHours().toString().padStart(2, "0");
  const minutes = date.getMinutes().toString().padStart(2, "0");
  const day = date.getDate().toString().padStart(2, "0");
  const month = (date.getMonth() + 1).toString().padStart(2, "0");
  return `${hours}:${minutes} (${day}/${month})`;
}

function DeliveryStatusBadge({ status }: { status?: DeliveryStatus }) {
  if (!status) return null;

  switch (status) {
    case "PENDING":
      return (
        <span className="inline-flex items-center gap-1 text-[10px] text-slate-400" title="Đang gửi">
          <span className="animate-spin text-[9px]">⏳</span> Đang gửi
        </span>
      );
    case "SENT":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-300" title="Đã gửi">
          <span>✓</span> Đã gửi
        </span>
      );
    case "DELIVERED":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] text-slate-200" title="Đã nhận">
          <span className="font-bold">✓✓</span> Đã nhận
        </span>
      );
    case "READ":
      return (
        <span className="inline-flex items-center gap-0.5 text-[10px] font-semibold text-sky-200" title="Đã đọc">
          <span className="font-bold text-sky-300">✓✓</span> Đã đọc
        </span>
      );
    case "FAILED":
      return (
        <span className="inline-flex items-center gap-1 text-[10px] text-rose-400 font-semibold" title="Gửi thất bại">
          <span>⚠️</span> Lỗi gửi
        </span>
      );
    default:
      return null;
  }
}

export function InboxPageFeature() {
  const [selectedCard, setSelectedCard] = useState<CardChannel>("messenger");
  const [inboxCategory, setInboxCategory] = useState("Your inbox");
  const [surveyValue, setSurveyValue] = useState<number | null>(null);
  const [showSurvey, setShowSurvey] = useState(true);
  const [replyText, setReplyText] = useState("");
  const [detailsTab, setDetailsTab] = useState<"details" | "copilot">("details");

  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoadingMessages, setIsLoadingMessages] = useState(false);
  const messagesEndRef = useRef<HTMLDivElement>(null);

  const cardsData = [
    {
      id: "messenger" as const,
      title: "Tám Khổng · [Messenger]",
      subtitle: "Xin chào! Cho mình hỏi cách cài đặt Widget Messenger...",
      time: "15m",
      color: "bg-sky-500",
      icon: "💬",
    },
    {
      id: "email" as const,
      title: "Báo Giá Enterprise · [Email]",
      subtitle: "Kính gửi bộ phận hỗ trợ, Cho tôi hỏi giá gói Enterprise...",
      time: "2h",
      color: "bg-indigo-500",
      icon: "✉️",
    },
    {
      id: "whatsapp" as const,
      title: "WhatsApp Customer · [WhatsApp]",
      subtitle: "Hello! Can I connect my WhatsApp Business API key...",
      time: "1d",
      color: "bg-green-500",
      icon: "📞",
    },
    {
      id: "phone" as const,
      title: "Tư vấn Bảo Hành · [Phone Call]",
      subtitle: "Ghi âm cuộc gọi hỗ trợ về chính sách bảo hành...",
      time: "3d",
      color: "bg-rose-500",
      icon: "☎️",
    },
  ];

  // Fetch messages when selected card changes
  useEffect(() => {
    let isMounted = true;
    setIsLoadingMessages(true);

    const conversationId = `conv-${selectedCard}`;
    messageService
      .getMessagesByConversation(conversationId)
      .then((data) => {
        if (isMounted) {
          setMessages(data);
          setIsLoadingMessages(false);
        }
      })
      .catch(() => {
        if (isMounted) setIsLoadingMessages(false);
      });

    return () => {
      isMounted = false;
    };
  }, [selectedCard]);

  // Scroll to bottom when messages update
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  const handleSendMessage = async () => {
    if (!replyText.trim()) return;

    const textToSend = replyText;
    setReplyText("");

    const newMsg = await messageService.sendMessage({
      conversation_id: `conv-${selectedCard}`,
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: "agent-current",
      sender_name: "Tám Khổng (Agent)",
      message_type: "TEXT",
      content: textToSend,
      delivery_status: "READ",
    });

    setMessages((prev) => [...prev, newMsg]);
  };

  return (
    <div className="flex flex-col h-full w-full overflow-hidden bg-[#090a0d] text-white">
      {/* 4-Column Layout */}
      <div className="grid h-full min-h-0 w-full flex-1 grid-cols-1 divide-x divide-white/5 lg:grid-cols-[240px_300px_1fr_280px]">
        
        {/* Column 1: Local Navigation */}
        <section className="flex flex-col bg-[#0c0d11] p-3 overflow-y-auto no-scrollbar">
          <div className="flex items-center justify-between px-2 pb-3 pt-1">
            <div className="text-lg font-bold tracking-tight text-white">Inbox</div>
            <button className="flex h-8 w-8 items-center justify-center rounded-xl bg-white/10 text-lg hover:bg-white/20 transition">
              +
            </button>
          </div>

          {/* Search box */}
          <div className="relative mb-4 px-2">
            <input
              type="text"
              placeholder="Search..."
              className="w-full rounded-xl bg-white/5 border border-white/5 pl-8 pr-3 py-1.5 text-xs placeholder-slate-500 outline-none focus:border-white/10"
            />
            <span className="absolute left-4 top-1/2 -translate-y-1/2 text-slate-500 text-xs">⌕</span>
          </div>

          {/* Categories */}
          <div className="space-y-0.5 mb-6">
            {[
              { name: "Your inbox", count: "4" },
              { name: "Mentions", count: "0" },
              { name: "Created by you", count: "0" },
              { name: "All", count: "4" },
              { name: "Unassigned", count: "0" },
              { name: "Spam", count: "0" },
            ].map((cat) => (
              <button
                key={cat.name}
                onClick={() => setInboxCategory(cat.name)}
                className={[
                  "flex w-full items-center justify-between rounded-xl px-3 py-2 text-left text-xs font-semibold transition-colors",
                  inboxCategory === cat.name
                    ? "bg-white/10 text-white"
                    : "text-slate-400 hover:bg-white/5 hover:text-white",
                ].join(" ")}
              >
                <span>{cat.name}</span>
                {cat.count && (
                  <span className="rounded-full bg-white/5 px-1.5 py-0.5 text-[10px] text-slate-400">
                    {cat.count}
                  </span>
                )}
              </button>
            ))}
          </div>

          {/* Groups list accordions */}
          <div className="space-y-4 text-xs font-semibold text-slate-400">
            <div>
              <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
                <span className="text-[10px] uppercase tracking-wider">Service Queue</span>
                <span className="opacity-0 group-hover:opacity-100 transition-opacity">+</span>
              </div>
              <div className="space-y-0.5 pl-3">
                {["All conversations", "Resolved", "Needs teammate input", "Escalated & Handoff", "Pending"].map((sub) => (
                  <button key={sub} className="block w-full py-1 text-left hover:text-white transition">
                    • {sub}
                  </button>
                ))}
              </div>
            </div>

            <div>
              <div className="flex items-center justify-between px-3 pb-1 hover:text-white cursor-pointer group">
                <span className="text-[10px] uppercase tracking-wider">Team inboxes</span>
                <span>+</span>
              </div>
            </div>
          </div>

          {/* Setup Box */}
          <div className="mt-auto p-2.5 bg-gradient-to-br from-indigo-950/40 to-slate-900 rounded-2xl border border-white/5">
            <div className="text-[11px] font-semibold text-indigo-400">Connected Channels</div>
            <p className="text-[10px] text-slate-400 mt-1 leading-normal">
              Message Service Backend is listening on port 8087 (Golang + MongoDB).
            </p>
          </div>
        </section>

        {/* Column 2: Conversational Cards List */}
        <section className="flex flex-col bg-[#11141b] overflow-y-auto no-scrollbar">
          {/* Header */}
          <div className="flex items-center justify-between border-b border-white/5 px-4 py-3">
            <div className="flex items-center gap-2">
              <span className="text-sm font-semibold">Tám Khổng</span>
              <span className="rounded-full bg-emerald-500/10 border border-emerald-500/20 px-2 py-0.5 text-[10px] font-medium text-emerald-400">
                4 Open
              </span>
            </div>
            <div className="flex gap-2">
              <button className="text-slate-400 hover:text-white text-xs">🔍</button>
              <button className="text-slate-400 hover:text-white text-xs">Last activity ⌄</button>
            </div>
          </div>

          {/* Cards */}
          <div className="flex-1 divide-y divide-white/5">
            {cardsData.map((card) => (
              <button
                key={card.id}
                onClick={() => setSelectedCard(card.id)}
                className={[
                  "w-full text-left p-4 transition-colors flex items-start gap-3.5",
                  selectedCard === card.id
                    ? "bg-white/5 border-l-2 border-sky-500"
                    : "hover:bg-white/2 border-l-2 border-transparent",
                ].join(" ")}
              >
                <div className={["flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-lg font-bold shadow-sm", card.color].join(" ")}>
                  {card.icon}
                </div>
                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1.5">
                    <span className="text-xs font-semibold text-white truncate">{card.title}</span>
                    <span className="text-[10px] text-slate-500 shrink-0">{card.time}</span>
                  </div>
                  <p className="mt-1 text-xs text-slate-400 truncate leading-relaxed">
                    {card.subtitle}
                  </p>
                </div>
              </button>
            ))}
          </div>
        </section>

        {/* Column 3: Active Chat Window Canvas (Messages Stream Area) */}
        <section className="flex flex-col bg-[#141822] overflow-hidden">
          {/* Header */}
          <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
            <div className="flex items-center gap-3">
              <div className="flex items-center gap-2">
                <span className="font-semibold text-sm capitalize">{selectedCard} Conversation</span>
                <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
              </div>
              <span className="text-[10px] bg-sky-500/10 border border-sky-500/20 text-sky-400 px-2 py-0.5 rounded-full font-medium">
                Live Thread
              </span>
            </div>
            
            {/* Control buttons */}
            <div className="flex items-center gap-2">
              <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">📊</button>
              <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">⋮</button>
              
              <button
                onClick={() => alert("Closing session")} 
                className="ml-2 rounded-lg bg-white px-3.5 py-1 text-xs font-bold text-slate-900 shadow-sm transition hover:bg-slate-200"
              >
                Close Chat
              </button>
            </div>
          </div>

          {/* Messages Stream Container */}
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
              messages.map((msg) => {
                const isCustomer = msg.sender_type === "CUSTOMER" || msg.direction === "INBOUND";
                const isBot = msg.sender_type === "BOT";
                const isAgent = msg.sender_type === "AGENT" || msg.direction === "OUTBOUND";

                return (
                  <div
                    key={msg.id}
                    className={[
                      "flex items-end gap-3 w-full",
                      isCustomer ? "justify-start" : "justify-end",
                    ].join(" ")}
                  >
                    {/* Customer Avatar (Left side) */}
                    {isCustomer && (
                      <div className="h-8 w-8 shrink-0 rounded-full border border-slate-700 bg-slate-800 overflow-hidden flex items-center justify-center text-xs font-bold text-slate-200">
                        {msg.sender_avatar ? (
                          <img src={msg.sender_avatar} alt="Customer" className="h-full w-full object-cover" />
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
                            {msg.sender_name || (isCustomer ? "Khách hàng" : isBot ? "Fin AI Bot" : "Agent")}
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
                        {msg.content}
                      </div>

                      {/* Attachments if any */}
                      {msg.attachments && msg.attachments.length > 0 && (
                        <div className="mt-3 pt-2 border-t border-white/10 space-y-1.5">
                          {msg.attachments.map((att) => (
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
                        <span>{formatTimestamp(msg.sent_at)}</span>
                        
                        {/* Only show delivery status for Agent/Outbound messages */}
                        {(isAgent || msg.direction === "OUTBOUND") && (
                          <DeliveryStatusBadge status={msg.delivery_status} />
                        )}
                      </div>
                    </div>

                    {/* Agent Avatar (Right side) */}
                    {isAgent && (
                      <div className="h-8 w-8 shrink-0 rounded-full border border-sky-400/30 bg-sky-600 flex items-center justify-center text-xs font-bold text-white shadow-md">
                        🎧
                      </div>
                    )}
                  </div>
                );
              })
            )}

            <div ref={messagesEndRef} />
          </div>

          {/* Reply Input Control Footer */}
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
              onChange={(e) => setReplyText(e.target.value)}
              onKeyDown={(e) => {
                if (e.key === "Enter" && !e.shiftKey) {
                  e.preventDefault();
                  handleSendMessage();
                }
              }}
              placeholder="Nhập câu trả lời cho khách hàng... (Nhấn Enter để gửi)"
              className="w-full min-h-[4.5rem] rounded-xl bg-[#0b0e14] border border-white/5 p-3 text-xs placeholder-slate-600 outline-none focus:border-white/10 resize-none text-white leading-relaxed"
            />
            
            <div className="flex justify-between items-center mt-2.5">
              <div className="flex gap-3 text-slate-400 text-sm">
                <button className="hover:text-white transition" title="Đính kèm file">📎</button>
                <button className="hover:text-white transition" title="Biểu tượng cảm xúc">🙂</button>
                <button className="hover:text-white transition" title="Mẫu câu trả lời nhanh">💡</button>
              </div>
              
              <button
                onClick={handleSendMessage}
                disabled={!replyText.trim()}
                className={[
                  "rounded-full px-5 py-2 text-xs font-bold shadow-md transition flex items-center gap-1.5",
                  replyText.trim()
                    ? "bg-[#2ea2f8] text-white hover:bg-sky-400 active:scale-95" 
                    : "bg-white/5 text-slate-500 cursor-not-allowed"
                ].join(" ")}
              >
                <span>Gửi tin nhắn</span>
                <span>➔</span>
              </button>
            </div>
          </div>
        </section>

        {/* Column 4: Right Sidebar Details panel */}
        <section className="flex flex-col bg-[#0c0d11] p-3.5 overflow-y-auto">
          {/* Tabs */}
          <div className="flex border-b border-white/5 mb-4 text-xs font-semibold">
            <button
              onClick={() => setDetailsTab("details")}
              className={[
                "flex-1 pb-2 border-b-2 text-center transition",
                detailsTab === "details"
                  ? "border-sky-500 text-white"
                  : "border-transparent text-slate-500 hover:text-white",
              ].join(" ")}
            >
              Details
            </button>
            <button
              onClick={() => setDetailsTab("copilot")}
              className={[
                "flex-1 pb-2 border-b-2 text-center transition",
                detailsTab === "copilot"
                  ? "border-sky-500 text-white"
                  : "border-transparent text-slate-500 hover:text-white",
              ].join(" ")}
            >
              Copilot
            </button>
          </div>

          {detailsTab === "details" ? (
            <div className="space-y-4 text-xs">
              {/* Assignee */}
              <div className="pb-3 border-b border-white/5">
                <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500">Assignee</div>
                <div className="mt-2 flex items-center gap-2">
                  <div className="h-6 w-6 rounded-full bg-sky-600 flex items-center justify-center text-[10px] font-bold">
                    TK
                  </div>
                  <span className="font-semibold text-slate-200">Tám Khổng (Agent)</span>
                </div>
                <div className="mt-1 text-[10px] text-slate-500">Channel: {selectedCard.toUpperCase()}</div>
              </div>

              {/* Delivery Status Legend */}
              <div className="pb-3 border-b border-white/5">
                <div className="text-[10px] font-bold uppercase tracking-wider text-slate-500 mb-2">
                  Chú giải Trạng thái (Delivery Status)
                </div>
                <div className="space-y-1.5 text-[11px] text-slate-400">
                  <div className="flex items-center gap-2">
                    <span className="text-[9px]">⏳</span> <span>PENDING: Đang chờ gửi</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <span>✓</span> <span>SENT: Đã gửi thành công</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <span className="font-bold">✓✓</span> <span>DELIVERED: Đã đến thiết bị</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <span className="font-bold text-sky-400">✓✓</span> <span>READ: Đối phương đã đọc</span>
                  </div>
                  <div className="flex items-center gap-2">
                    <span>⚠️</span> <span className="text-rose-400">FAILED: Lỗi kết nối/gửi thất bại</span>
                  </div>
                </div>
              </div>

              {/* Conversation Attributes Accordion */}
              <div>
                <div className="flex justify-between items-center text-[10px] font-bold uppercase tracking-wider text-slate-500">
                  <span>Conversation attributes</span>
                  <span>⌄</span>
                </div>
                
                <div className="mt-3.5 space-y-3 font-semibold">
                  <div>
                    <div className="text-[10px] text-slate-500">Selected Channel</div>
                    <div className="text-sky-400 capitalize mt-0.5">{selectedCard}</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">Backend Endpoint</div>
                    <div className="text-slate-300 mt-0.5 font-mono text-[10px]">:8087/api/v1/messages</div>
                  </div>
                  <div>
                    <div className="text-[10px] text-slate-500">Storage DB</div>
                    <div className="text-emerald-400 mt-0.5">MongoDB Atlas (message_service_db)</div>
                  </div>
                </div>
              </div>
            </div>
          ) : (
            <div className="text-xs space-y-3">
              <div className="rounded-xl bg-gradient-to-r from-sky-500/10 to-indigo-500/10 border border-sky-500/20 p-3 leading-normal">
                <span className="font-bold text-sky-400 block mb-1">🤖 AI Copilot Active</span>
                Ask questions about this customer account or request draft suggestions from your knowledge base.
              </div>
              <input
                type="text"
                placeholder="Ask Copilot..."
                className="w-full rounded-lg bg-white/5 border border-white/5 p-2 text-xs placeholder-slate-500 outline-none focus:border-white/10"
              />
            </div>
          )}
        </section>

      </div>
    </div>
  );
}
