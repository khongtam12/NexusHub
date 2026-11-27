"use client";

import { useState, type ReactNode } from "react";
import { ConversationListItem } from "@/services/conversation.service";
import { getChannelMeta } from "../utils/channel-meta";
import { formatLastMessagePreview } from "../utils/inbox-helpers";
import { Avatar } from "@/components/ui/avatar";
import { SlaBadge } from "@/features/dashboard/slas/components/sla-badge";
import { useNow } from "@/features/dashboard/slas/hooks/use-now";
import { TicketBadge } from "@/features/dashboard/tickets/components/ticket-badge";
import { resolveMessageTimestamp } from "@/services/message.service";

export type CardChannel = "messenger" | "email" | "whatsapp" | "phone";

interface ConversationListProps {
  user?: { name?: string } | null;
  title?: string;
  isSidebarOpen?: boolean;
  onToggleSidebar?: () => void;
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
  headerSlot?: ReactNode;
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
  title,
  isSidebarOpen = true,
  onToggleSidebar,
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
  headerSlot,
}: ConversationListProps) {
  const [openMenuId, setOpenMenuId] = useState<string | null>(null);
  // Một đồng hồ chung cho badge SLA của cả danh sách.
  const now = useNow();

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
      className="flex flex-col bg-[#11151E] overflow-y-auto no-scrollbar min-w-0"
    >
      <div className="sticky top-0 z-10 flex items-center justify-between gap-2 border-b border-white/[0.06] bg-[#11151E]/95 backdrop-blur-xs px-3 py-2.5 shrink-0">
        <div className="flex items-center gap-1.5 min-w-0">
          {!isSidebarOpen && onToggleSidebar && (
            <button
              type="button"
              onClick={onToggleSidebar}
              title="Show views sidebar"
              aria-label="Show views sidebar"
              className="flex h-6 w-6 shrink-0 items-center justify-center rounded-md text-slate-400 hover:bg-white/[0.07] hover:text-slate-100 transition cursor-pointer"
            >
              <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" className="h-3.5 w-3.5">
                <rect x="3" y="4" width="18" height="16" rx="2" />
                <path d="M9 4v16" />
              </svg>
            </button>
          )}
          <span className="text-[13px] font-semibold text-slate-100 truncate">
            {title || user?.name || "Inbox"}
          </span>
          {!isLoading && conversations.length > 0 && (
            <span className="rounded-full bg-white/[0.06] px-1.5 py-0.5 text-[10px] font-medium text-slate-400 tabular-nums shrink-0">
              {conversations.length}
            </span>
          )}
        </div>
        <div className="flex shrink-0">
          <button
            type="button"
            className="text-slate-400 hover:text-slate-200 text-[11px] font-medium transition cursor-pointer"
          >
            Last activity ▾
          </button>
        </div>
      </div>

      {headerSlot && <div className="shrink-0">{headerSlot}</div>}

      <div className="flex-1 divide-y divide-white/[0.05]">
        {isLoading ? (
          <div className="p-5 space-y-3">
            {[0, 1, 2, 3].map((idx) => (
              <div key={idx} className="flex items-start gap-3 animate-pulse">
                <div className="h-9 w-9 rounded-xl bg-white/[0.06] shrink-0" />
                <div className="flex-1 space-y-2 pt-0.5">
                  <div className="flex justify-between gap-2">
                    <div className="h-3 w-24 rounded bg-white/[0.07]" />
                    <div className="h-2.5 w-12 rounded bg-white/[0.05]" />
                  </div>
                  <div className="h-2.5 w-4/5 rounded bg-white/[0.05]" />
                </div>
              </div>
            ))}
          </div>
        ) : conversations.length > 0 ? (
          conversations.map((conv) => {
            const isSelected = selectedConvId === conv.id;
            const channel = toCardChannel(conv.channelType);
            const meta = getChannelMeta(conv.channelType);
            const contactName = conv.contactName || conv.contactId || "Customer";
            const hasUnread = !!(conv.unreadCount && conv.unreadCount > 0);

            return (
              <button
                key={conv.id}
                onClick={() => onSelectCard(channel, conv.id)}
                className={[
                  "w-full text-left px-3.5 py-3 transition-colors flex items-start gap-3 group relative cursor-pointer",
                  isSelected
                    ? "bg-blue-500/[0.1] border-l-2 border-blue-400"
                    : hasUnread
                      ? "bg-sky-500/[0.04] hover:bg-white/[0.04] border-l-2 border-sky-400/70"
                      : "hover:bg-white/[0.03] border-l-2 border-transparent",
                ].join(" ")}
              >
                {/* 🖼️ Avatar thật (kèm Sub-Badge) hoặc Icon Kênh Thương Hiệu 38x38px */}
                <Avatar
                  src={conv.contactAvatarUrl}
                  name={contactName}
                  size={36}
                  shape="rounded"
                  className="border border-white/10"
                  badge={
                    <span
                      className={`flex h-4 w-4 items-center justify-center rounded-full text-[9px] text-white shadow-md border border-[#11141b] ${meta.badgeBg}`}
                      title={meta.label}
                    >
                      {meta.icon}
                    </span>
                  }
                  fallback={
                    <div
                      className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-xl text-sm font-bold shadow-sm ${meta.containerStyle}`}
                      title={meta.label}
                    >
                      {meta.icon}
                    </div>
                  }
                />

                <div className="flex-1 min-w-0">
                  <div className="flex items-center justify-between gap-1.5">
                    <span
                      className={[
                        "text-xs truncate",
                        hasUnread ? "font-bold text-white" : "font-semibold text-slate-300",
                      ].join(" ")}
                    >
                          {conv.contactName || conv.contactId || "Customer"}
                    </span>

                    <div className="flex items-center gap-1.5 shrink-0">
                      <span className="text-[10px] text-slate-400 font-medium tabular-nums">
                        {formatTimestamp(
                          resolveMessageTimestamp(
                            conv.lastMessageSentAt,
                            conv.updatedAt || conv.createdAt
                          )
                        )}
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
                          title="More options"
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
                                  <span>Mark as read</span>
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

                                  <span>Mark as unread</span>
                                </span>
                              )}

                              <span
                                onClick={(e) => {
                                  e.stopPropagation();
                                  setOpenMenuId(null);
                                }}
                                className="w-full flex items-center gap-2 px-2.5 py-1.5 text-xs text-slate-400 hover:text-white hover:bg-white/10 rounded-lg transition text-left cursor-pointer border-t border-white/5 mt-0.5 pt-1.5"
                              >

                                <span>Pin conversation</span>
                              </span>
                            </div>
                          </>
                        )}
                      </div>
                    </div>
                  </div>

                  <p
                    className={[
                      "text-xs truncate leading-relaxed mt-0.5",
                      hasUnread ? "font-semibold text-slate-200" : "text-slate-400",
                    ].join(" ")}
                  >
                    {formatLastMessagePreview(conv.lastMessageContent)}
                  </p>

                  {(conv.ticket || conv.sla) && (
                    <div className="flex flex-wrap items-center gap-1.5 mt-1.5 empty:hidden">
                      <TicketBadge ticket={conv.ticket} />
                      <SlaBadge sla={conv.sla} now={now} />
                    </div>
                  )}
                </div>
              </button>
            );
          })
        ) : (
          <div className="p-6 text-center text-xs text-slate-500">
            No conversations yet.
          </div>
        )}

        {isLoadingMore && (
          <div className="p-3 text-center text-xs text-slate-400">
            <span className="animate-spin inline-block mr-1">...</span> Loading more conversations...
          </div>
        )}
      </div>
    </section>
  );
}
