"use client";

import { useEffect, useState } from "react";
import { toast } from "@/components/ui/toast";
import { conversationService, type ConversationListItem } from "@/services/conversation.service";
import { getChannelMeta } from "../../utils/channel-meta";
import { formatLastMessagePreview } from "../../utils/inbox-helpers";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatInboxTimestamp } from "@/utils/workspace-time";
import {
  MessageOutlined,
  ClockCircleOutlined,
  ReloadOutlined,
  LoadingOutlined,
} from "@ant-design/icons";

const PAGE_SIZE = 5;

const STATUS_CONFIG: Record<string, { label: string; dotClass: string; textClass: string }> = {
  BOT_HANDLED: { label: "Bot", dotClass: "bg-purple-400", textClass: "text-purple-300" },
  PENDING_AGENT: { label: "Pending", dotClass: "bg-amber-400", textClass: "text-amber-300" },
  AGENT_HANDLED: { label: "Open", dotClass: "bg-sky-400", textClass: "text-sky-300" },
  RESOLVED: { label: "Resolved", dotClass: "bg-emerald-400", textClass: "text-emerald-300" },
};

interface InboxRecentConversationsProps {
  conversationId: string;
  onSelectConversation?: (conversation: ConversationListItem) => void;
}

export function InboxRecentConversations({ conversationId, onSelectConversation }: InboxRecentConversationsProps) {
  const timezone = useWorkspaceTimezone();
  const [conversations, setConversations] = useState<ConversationListItem[]>([]);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [hasError, setHasError] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    let cancelled = false;
    conversationService
      .getRecentConversations(conversationId, 0, PAGE_SIZE)
      .then((result) => {
        if (cancelled) return;
        setConversations(result.conversations);
        setHasMore(result.hasMore);
        setPage(0);
        setIsLoading(false);
      })
      .catch((err) => {
        console.error("Failed to load recent conversations", err);
        if (cancelled) return;
        setHasError(true);
        setIsLoading(false);
      });
    return () => {
      cancelled = true;
    };
  }, [conversationId, attempt]);

  const handleRetry = () => {
    setHasError(false);
    setIsLoading(true);
    setAttempt((current) => current + 1);
  };

  const handleLoadMore = async () => {
    if (isLoadingMore) return;
    try {
      setIsLoadingMore(true);
      const nextPage = page + 1;
      const result = await conversationService.getRecentConversations(conversationId, nextPage, PAGE_SIZE);
      setConversations((current) => {
        const existingIds = new Set(current.map((conversation) => conversation.id));
        return [...current, ...result.conversations.filter((conversation) => !existingIds.has(conversation.id))];
      });
      setHasMore(result.hasMore);
      setPage(nextPage);
    } catch (err) {
      console.error("Failed to load more conversations", err);
      toast.error("Failed to load more conversations");
    } finally {
      setIsLoadingMore(false);
    }
  };

  if (isLoading) {
    return (
      <div className="py-3 flex items-center justify-center gap-1.5 text-xs text-slate-500">
        <LoadingOutlined className="text-xs" />
        <span>Loading conversations...</span>
      </div>
    );
  }

  if (hasError) {
    return (
      <div className="py-2.5 text-center text-xs text-slate-400 space-y-1">
        <p>Failed to load conversations</p>
        <button
          type="button"
          onClick={handleRetry}
          className="inline-flex items-center gap-1 text-sky-400 hover:text-sky-300 font-medium transition"
        >
          <ReloadOutlined className="text-[10px]" /> Try again
        </button>
      </div>
    );
  }

  if (conversations.length === 0) {
    return <div className="py-3 text-center text-xs text-slate-500 italic">No other conversations found</div>;
  }

  return (
    <div className="space-y-1.5 pt-1 text-[11px]">
      <div className="flex items-center justify-between text-[10px] text-slate-400 font-medium px-0.5">
        <span>History</span>
        <span className="text-slate-500">{conversations.length} {conversations.length === 1 ? "conversation" : "conversations"}</span>
      </div>
      <div className="max-h-60 overflow-y-auto pr-1 space-y-1.5">
        <ul className="space-y-1.5">
          {conversations.map((conversation) => {
            const meta = getChannelMeta(conversation.channelType);
            const status = conversation.status || "";
            const statusConfig = STATUS_CONFIG[status] || {
              label: status,
              dotClass: "bg-slate-400",
              textClass: "text-slate-300",
            };

            return (
              <li key={conversation.id}>
                <button
                  type="button"
                  onClick={() => onSelectConversation?.(conversation)}
                  className="w-full rounded-lg border border-white/[0.06] bg-white/[0.03] p-2 text-left transition hover:bg-white/[0.07] hover:border-white/10 group cursor-pointer"
                >
                  <div className="flex items-center gap-2">
                    <span className="flex items-center justify-center w-5 h-5 rounded bg-white/[0.06] border border-white/10 shrink-0 text-xs">
                      <MessageOutlined className="text-white text-[11px]" />
                    </span>
                    <span className="min-w-0 truncate text-slate-200 group-hover:text-white font-medium text-[11px]">
                      {formatLastMessagePreview(conversation.lastMessageContent) || "No message content"}
                    </span>
                  </div>
                  <div className="mt-1.5 flex items-center justify-between gap-2 text-[10px] text-slate-400">
                    <div className="flex items-center gap-1.5 min-w-0 truncate">
                      <span className="flex items-center gap-1 shrink-0">
                        <span className={`w-1.5 h-1.5 rounded-full ${statusConfig.dotClass}`} />
                        <span className={statusConfig.textClass}>{statusConfig.label}</span>
                      </span>
                      {conversation.inboxName && (
                        <>
                          <span className="text-slate-600">·</span>
                          <span className="truncate text-slate-400">{conversation.inboxName}</span>
                        </>
                      )}
                    </div>
                    <span className="shrink-0 flex items-center gap-1 text-slate-500">
                      <ClockCircleOutlined className="text-[9px]" />
                      <span>{formatInboxTimestamp(conversation.lastMessageSentAt || conversation.createdAt, timezone)}</span>
                    </span>
                  </div>
                </button>
              </li>
            );
          })}
        </ul>

        {hasMore && (
          <button
            type="button"
            disabled={isLoadingMore}
            onClick={handleLoadMore}
            className="w-full py-1.5 text-center text-[11px] text-sky-400 hover:text-sky-300 font-medium transition disabled:cursor-not-allowed disabled:opacity-50 cursor-pointer"
          >
            {isLoadingMore ? "Loading more..." : "View more conversations"}
          </button>
        )}
      </div>
    </div>
  );
}
