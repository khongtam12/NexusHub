"use client";

import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { useState } from "react";
import { useRouter } from "next/navigation";
import { Popover } from "antd";
import { ContactsNavSidebar } from "@/components/crm/contacts-nav-sidebar";
import { ConversationListItem } from "@/services/conversation.service";
import { getChannelMeta } from "@/features/dashboard/inbox/utils/channel-meta";
import { formatRelativeTime } from "@/features/dashboard/inbox/utils/inbox-helpers";
import { useConversationFeed, type ConversationFeedTab } from "./use-conversation-feed";
import { groupConversationsByDay } from "./group-by-day";
import { Avatar } from "@/components/ui/avatar";

const TAB_LABELS: Record<ConversationFeedTab, string> = {
  active: "Open",
  resolved: "Resolved",
  spam: "Spam",
};

function ConversationRow({ conv, onOpen }: { conv: ConversationListItem; onOpen: (id: string) => void }) {
  const meta = getChannelMeta(conv.channelType);
  const contactName = conv.contactName || conv.contactId || "Customer";
  const isAgentLast = (conv.lastMessageSenderType || "").toUpperCase() === "AGENT";
  const hasUnread = !!(conv.unreadCount && conv.unreadCount > 0);

  return (
    <button
      type="button"
      onClick={() => onOpen(conv.id)}
      className="flex w-full flex-col gap-2 rounded-xl border border-white/10 bg-white/[0.02] p-4 text-left transition hover:border-white/20 hover:bg-white/5"
    >
      <div className="flex items-start gap-3">
        <Avatar
          src={conv.contactAvatarUrl}
          name={contactName}
          size={36}
          className="border border-white/10"
          fallback={
            isAgentLast ? (
              <div className="flex h-9 w-9 shrink-0 items-center justify-center rounded-full bg-white/10 text-slate-400">
                <svg viewBox="0 0 24 24" fill="currentColor" className="h-5 w-5">
                  <path d="M12 12a5 5 0 1 0 0-10 5 5 0 0 0 0 10zm0 2c-4.42 0-8 2.24-8 5v1a1 1 0 0 0 1 1h14a1 1 0 0 0 1-1v-1c0-2.76-3.58-5-8-5z" />
                </svg>
              </div>
            ) : (
              <div className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full text-sm font-bold ${meta.containerStyle}`}>
                {contactName.slice(0, 1).toUpperCase()}
              </div>
            )
          }
        />

        <div className="min-w-0 flex-1 pt-0.5">
          <p className="text-sm text-slate-200">
            {isAgentLast ? (
              <>
                You replied to <span className="font-semibold text-white">{contactName}</span>
              </>
            ) : (
              <>
                <span className="font-semibold text-white">{contactName}</span> messaged you
              </>
            )}
          </p>
          {conv.inboxName && <p className="mt-0.5 text-xs text-slate-500">{conv.inboxName}</p>}
        </div>

        <span className="mt-0.5 shrink-0 whitespace-nowrap text-xs text-slate-500">
          {formatRelativeTime(conv.lastMessageSentAt || conv.createdAt)}
          {hasUnread ? ". Not seen yet" : ""}
        </span>
      </div>

      <div className="flex items-end justify-between gap-3 pl-[3.25rem]">
        <div className="flex min-w-0 flex-1 items-center gap-2">
          <span
            className={`inline-flex shrink-0 items-center gap-1 rounded-full px-1.5 py-0.5 text-[11px] font-medium ${meta.containerStyle}`}
          >
            <span>{meta.icon}</span>
            {meta.label}
          </span>
          {conv.lastMessageContent && (
            <p className="min-w-0 flex-1 truncate text-sm text-slate-500">{conv.lastMessageContent}</p>
          )}
        </div>
        {hasUnread && <span className="shrink-0 text-sm tabular-nums text-slate-500">{conv.unreadCount}</span>}
      </div>
    </button>
  );
}

function TabPicker({
  activeTab,
  totalElements,
  onSelect,
}: {
  activeTab: ConversationFeedTab;
  totalElements: number;
  onSelect: (tab: ConversationFeedTab) => void;
}) {
  const [open, setOpen] = useState(false);

  return (
    <Popover
      trigger="click"
      open={open}
      onOpenChange={setOpen}
      placement="bottomLeft"
      content={
        <div className="w-40">
          {(Object.keys(TAB_LABELS) as ConversationFeedTab[]).map((tab) => (
            <button
              key={tab}
              type="button"
              onClick={() => {
                onSelect(tab);
                setOpen(false);
              }}
              className={`block w-full rounded px-2 py-1.5 text-left text-sm ${
                tab === activeTab ? "bg-orange-500/10 text-orange-300" : "text-slate-200 hover:bg-white/5"
              }`}
            >
              {TAB_LABELS[tab]}
            </button>
          ))}
        </div>
      }
    >
      <button
        type="button"
        className="flex items-center gap-2 rounded-full border border-white/10 bg-white/5 px-3.5 py-1.5 text-sm font-medium text-slate-200 hover:bg-white/10"
      >
        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} className="h-4 w-4 text-slate-400">
          <path strokeLinecap="round" strokeLinejoin="round" d="M18 10h-1.26A8 8 0 1 0 9 20h9a5 5 0 0 0 0-10z" />
        </svg>
        {TAB_LABELS[activeTab]} {totalElements}
        <span className="text-xs text-slate-500">▾</span>
      </button>
    </Popover>
  );
}

export function ConversationsFeedPage() {
  const timezone = useWorkspaceTimezone();
  const router = useRouter();
  const [activeTab, setActiveTab] = useState<ConversationFeedTab>("active");
  const { conversations, totalElements, isLoading, hasMore, isLoadingMore, loadMore } = useConversationFeed(activeTab);
  const groups = groupConversationsByDay(conversations, timezone);

  const handleOpen = (conversationId: string) => {
    router.push(`/dashboard/inbox?conversationId=${encodeURIComponent(conversationId)}`);
  };

  const handleScroll = (e: React.UIEvent<HTMLDivElement>) => {
    const { scrollTop, scrollHeight, clientHeight } = e.currentTarget;
    if (scrollHeight - scrollTop - clientHeight < 80 && hasMore && !isLoadingMore) {
      loadMore();
    }
  };

  return (
    <div className="flex h-full overflow-hidden bg-[#090a0d]">
      <ContactsNavSidebar />

      <div onScroll={handleScroll} className="min-w-0 flex-1 overflow-y-auto px-8 py-6">
        <div className="mb-5">
          <TabPicker activeTab={activeTab} totalElements={totalElements} onSelect={setActiveTab} />
        </div>

        {isLoading ? (
          <div className="p-8 text-center text-sm text-slate-500">Loading conversations...</div>
        ) : groups.length === 0 ? (
          <div className="p-8 text-center text-sm text-slate-500">No conversations yet.</div>
        ) : (
          <div className="space-y-4">
            {groups.map((group) => (
              <div key={group.dateLabel} className="grid grid-cols-[110px_1fr] gap-4">
                <div className="pt-4 text-sm text-slate-500">{group.dateLabel}</div>
                <div className="min-w-0 space-y-3">
                  {group.items.map((conv) => (
                    <ConversationRow key={conv.id} conv={conv} onOpen={handleOpen} />
                  ))}
                </div>
              </div>
            ))}
            {isLoadingMore && <div className="py-4 text-center text-xs text-slate-500">Loading more...</div>}
          </div>
        )}
      </div>
    </div>
  );
}
