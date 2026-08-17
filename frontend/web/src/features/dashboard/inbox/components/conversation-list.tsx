"use client";

import { useState } from "react";
import { ConversationListItem } from "@/services/conversation.service";

export type CardChannel = "messenger" | "email" | "whatsapp" | "phone";

interface ConversationListProps {
  user?: { name?: string } | null;
  selectedCard: CardChannel;
  selectedConvId: string;
  conversations: ConversationListItem[];
  isLoading: boolean;
  hasMore?: boolean;
  isLoadingMore?: boolean;
  onLoadMore?: () => void;
  onSelectCard: (channel: CardChannel, convId: string) => void;
  onMarkAsRead?: (convId: string) => void;
  onMarkAsUnread?: (convId: string) => void;
  formatTimestamp: (isoString?: string) => string;
}

interface ChannelMeta {
  icon: string;
  label: string;
  badgeBg: string;
  textColor: string;
  containerStyle: string;
}

function getChannelMeta(channelType?: string): ChannelMeta {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") {
    return {
      icon: "✉️",
      label: "Email",
      badgeBg: "bg-indigo-600",
      textColor: "text-indigo-400",
      containerStyle: "bg-indigo-500/15 text-indigo-400 border border-indigo-500/20",
    };
  }
  if (normalized === "whatsapp") {
    return {
      icon: "📞",
      label: "WhatsApp",
      badgeBg: "bg-emerald-600",
      textColor: "text-emerald-400",
      containerStyle: "bg-emerald-500/15 text-emerald-400 border border-emerald-500/20",
    };
  }
  if (normalized === "phone" || normalized === "sms") {
    return {
      icon: "☎️",
      label: "Phone/SMS",
      badgeBg: "bg-rose-600",
      textColor: "text-rose-400",
      containerStyle: "bg-rose-500/15 text-rose-400 border border-rose-500/20",
    };
  }
  if (normalized.includes("zalo")) {
    return {
      icon: "📱",
      label: "Zalo",
      badgeBg: "bg-blue-600",
      textColor: "text-blue-400",
      containerStyle: "bg-blue-500/15 text-blue-400 border border-blue-500/20",
    };
  }
  if (normalized.includes("widget") || normalized.includes("web")) {
    return {
      icon: "🌐",
      label: "Web Widget",
      badgeBg: "bg-teal-600",
      textColor: "text-teal-400",
      containerStyle: "bg-teal-500/15 text-teal-400 border border-teal-500/20",
    };
  }
  // Default: Messenger
  return {
    icon: "💬",
    label: "Messenger",
    badgeBg: "bg-sky-600",
    textColor: "text-sky-400",
    containerStyle: "bg-sky-500/15 text-sky-400 border border-sky-500/20",
  };
}

function toCardChannel(channelType?: string): CardChannel {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") return "email";
  if (normalized === "whatsapp") return "whatsapp";
  if (normalized === "phone") return "phone";
  return "messenger";
}

export function ConversationList({
  user,
  selectedCard,
  selectedConvId,
  conversations,
  isLoading,
  hasMore,
  isLoadingMore,
  onLoadMore,
  onSelectCard,
  onMarkAsRead,
  onMarkAsUnread,
  formatTimestamp,
}: ConversationListProps) {
  const [openMenuId, setOpenMenuId] = useState<string | null>(null);

  const handleScroll = (e: React.UIEvent<HTMLDivElement>) => {
    const { scrollTop, scrollHeight, clientHeight } = e.currentTarget;
    if (scrollHeight - scrollTop - clientHeight < 50) {
      if (hasMore && !isLoadingMore && onLoadMore) {
        onLoadMore();
      }
    }
  };

  return (
    <section
      onScroll={handleScroll}
      className="flex flex-col bg-[#11141b] overflow-y-auto no-scrollbar"
    >
      <div className="flex items-center justify-between border-b border-white/5 px-4 py-3">
        <div className="flex items-center gap-2">
          <span className="text-sm font-semibold">{user?.name || "Agent"}</span>
        </div>
        <div className="flex gap-2">
          <button className="text-slate-400 hover:text-white text-xs">Last activity ▾</button>
        </div>
      </div>

      <div className="flex-1 divide-y divide-white/5">
        {isLoading ? (
          <div className="p-4 text-xs text-slate-500 text-center">
            <span className="animate-spin mr-1">⏳</span> Đang tải cuộc trò chuyện từ API...
          </div>
        ) : conversations.length > 0 ? (
          conversations.map((conv) => {
            const isSelected = selectedConvId === conv.id;
            const channel = toCardChannel(conv.channelType);
            const meta = getChannelMeta(conv.channelType);
            const contactName = conv.contactName || conv.contactId || "Khách hàng";
            const hasUnread = !!(conv.unreadCount && conv.unreadCount > 0);

            return (
              <button
                key={conv.id}
                onClick={() => onSelectCard(channel, conv.id)}
                className={[
                  "w-full text-left p-3.5 transition-colors flex items-start gap-3 group relative",
                  isSelected
                    ? "bg-white/5 border-l-2 border-sky-500"
                    : hasUnread
                      ? "bg-sky-950/20 border-l-2 border-sky-400"
                      : "hover:bg-white/2 border-l-2 border-transparent",
                ].join(" ")}
              >
                {/* 🖼️ Avatar thật (kèm Sub-Badge) hoặc Icon Kênh Thương Hiệu 38x38px */}
                {conv.contactAvatarUrl ? (
                  <div className="relative shrink-0 h-9 w-9">
                    <img
                      src={conv.contactAvatarUrl}
                      alt={contactName}
                      className="h-9 w-9 rounded-xl object-cover border border-white/10"
                    />
                    <span
                      className={`absolute -bottom-1 -right-1 flex h-4 w-4 items-center justify-center rounded-full text-[9px] text-white shadow-md border border-[#11141b] ${meta.badgeBg}`}
                      title={meta.label}
                    >
                      {meta.icon}
                    </span>
                  </div>
                ) : (
                  <div
                    className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-sm font-bold shadow-sm ${meta.containerStyle}`}
                    title={meta.label}
                  >
                    {meta.icon}
                  </div>
                )}

                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1.5">
                    <span
                      className={[
                        "text-xs truncate",
                        hasUnread ? "font-bold text-white" : "font-semibold text-slate-300",
                      ].join(" ")}
                    >
                      {conv.contactName || conv.contactId || "Khách hàng"}
                    </span>

                    <div className="flex items-center gap-1.5 shrink-0">
                      <span className="text-[10px] text-slate-400 font-medium tabular-nums">
                        {formatTimestamp(conv.lastMessageSentAt)}
                      </span>

                      {/* Badge đếm số tin nhắn chưa đọc */}
                      {hasUnread && (
                        <span className="flex h-4 min-w-[16px] px-1 items-center justify-center rounded-full bg-sky-500 text-[10px] font-extrabold text-white shadow-md tabular-nums animate-in zoom-in duration-150">
                          {conv.unreadCount! > 99 ? "99+" : conv.unreadCount}
                        </span>
                      )}

                      {/* Nút 3 chấm ⋮ mở Menu tùy chọn (Tùy chọn Đã đọc / Chưa đọc / Dễ mở rộng sau này) */}
                      <div className="relative shrink-0">
                        <span
                          onClick={(e) => {
                            e.stopPropagation();
                            setOpenMenuId((prev) => (prev === conv.id ? null : conv.id));
                          }}
                          className={[
                            "h-5 w-5 rounded-full hover:bg-white/15 flex items-center justify-center text-slate-400 hover:text-white transition cursor-pointer text-xs font-bold",
                            openMenuId === conv.id ? "flex bg-white/15 text-white" : "hidden group-hover:flex",
                          ].join(" ")}
                          title="Tùy chọn khác"
                        >
                          ⋮
                        </span>

                        {/* Popover Menu Tùy chọn */}
                        {openMenuId === conv.id && (
                          <>
                            <div
                              className="fixed inset-0 z-20"
                              onClick={(e) => {
                                e.stopPropagation();
                                setOpenMenuId(null);
                              }}
                            />

                            <div className="absolute right-0 top-6 z-30 min-w-[200px] bg-[#1a1f2c] border border-white/15 rounded-xl shadow-2xl p-1 animate-in fade-in zoom-in-95 duration-150">
                              {hasUnread ? (
                                <span
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    onMarkAsRead?.(conv.id);
                                    setOpenMenuId(null);
                                  }}
                                  className="w-full flex items-center gap-2 px-2.5 py-1.5 text-xs text-slate-200 hover:text-white hover:bg-white/10 rounded-lg transition text-left cursor-pointer"
                                >
                                  <span>✓</span>
                                  <span>Đánh dấu là đã đọc</span>
                                </span>
                              ) : (
                                <span
                                  onClick={(e) => {
                                    e.stopPropagation();
                                    onMarkAsUnread?.(conv.id);
                                    setOpenMenuId(null);
                                  }}
                                  className="w-full flex items-center gap-2 px-2.5 py-1.5 text-xs text-slate-200 hover:text-white hover:bg-white/10 rounded-lg transition text-left cursor-pointer"
                                >

                                  <span>Đánh dấu chưa đọc</span>
                                </span>
                              )}

                              <span
                                onClick={(e) => {
                                  e.stopPropagation();
                                  setOpenMenuId(null);
                                }}
                                className="w-full flex items-center gap-2 px-2.5 py-1.5 text-xs text-slate-400 hover:text-white hover:bg-white/10 rounded-lg transition text-left cursor-pointer border-t border-white/5 mt-0.5 pt-1.5"
                              >

                                <span>Ghim cuộc hội thoại</span>
                              </span>
                            </div>
                          </>
                        )}
                      </div>
                    </div>
                  </div>

                  <div className="flex items-center justify-between gap-1 mt-1">
                    <p
                      className={[
                        "text-xs truncate leading-relaxed flex-1",
                        hasUnread ? "font-semibold text-slate-200" : "text-slate-400",
                      ].join(" ")}
                    >
                      {conv.lastMessageContent || "Chưa có tin nhắn"}
                    </p>
                  </div>
                </div>
              </button>
            );
          })
        ) : (
          <div className="p-6 text-center text-xs text-slate-500">
            Chưa có cuộc hội thoại nào.
          </div>
        )}

        {isLoadingMore && (
          <div className="p-3 text-center text-xs text-slate-400">
            <span className="animate-spin inline-block mr-1">⏳</span> Đang tải thêm cuộc trò chuyện...
          </div>
        )}
      </div>
    </section>
  );
}
