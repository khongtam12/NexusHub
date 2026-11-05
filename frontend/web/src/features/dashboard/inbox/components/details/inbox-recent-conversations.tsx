"use client";

import { useEffect, useState } from "react";
import { toast } from "@/components/ui/toast";
import { conversationService, type ConversationListItem } from "@/services/conversation.service";
import { getChannelMeta } from "../../utils/channel-meta";
import { formatLastMessagePreview, formatTimestamp } from "../../utils/inbox-helpers";

const PAGE_SIZE = 5;

const STATUS_LABELS: Record<string, string> = {
  BOT_HANDLED: "Bot",
  PENDING_AGENT: "Pending",
  AGENT_HANDLED: "Open",
  RESOLVED: "Resolved",
};

interface InboxRecentConversationsProps {
  conversationId: string;
  onSelectConversation?: (conversation: ConversationListItem) => void;
}

export function InboxRecentConversations({ conversationId, onSelectConversation }: InboxRecentConversationsProps) {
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
    return <div className="py-2 text-center text-[11px] text-slate-500">Loading...</div>;
  }

  if (hasError) {
    return (
      <div className="py-2 text-center text-[11px] text-slate-500">
        <p>Failed to load conversations</p>
        <button type="button" onClick={handleRetry} className="mt-1 text-sky-400 hover:underline">
          Try again
        </button>
      </div>
    );
  }

  if (conversations.length === 0) {
    return <div className="py-2 text-center text-[11px] text-slate-500">No other conversations</div>;
  }

  return (
    <div className="space-y-1 pt-1 text-[11px]">
      <ul className="space-y-1">
        {conversations.map((conversation) => {
          const meta = getChannelMeta(conversation.channelType);
          const status = conversation.status || "";
          return (
            <li key={conversation.id}>
              <button
                type="button"
                onClick={() => onSelectConversation?.(conversation)}
                className="w-full rounded-lg border border-white/[0.06] bg-white/[0.03] px-2 py-1.5 text-left transition hover:bg-white/[0.07]"
              >
                <div className="flex items-center gap-1.5">
                  <span className="shrink-0" title={meta.label}>{meta.icon}</span>
                  <span className="min-w-0 truncate text-slate-200">
                    {formatLastMessagePreview(conversation.lastMessageContent)}
                  </span>
                </div>
                <div className="mt-0.5 flex items-center justify-between gap-2 text-[10px] text-slate-500">
                  <span className="min-w-0 truncate">
                    {[STATUS_LABELS[status] || status, conversation.inboxName].filter(Boolean).join(" · ")}
                  </span>
                  <span className="shrink-0">
                    {formatTimestamp(conversation.lastMessageSentAt || conversation.createdAt)}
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
          className="w-full py-1 text-sky-400 hover:underline disabled:cursor-not-allowed disabled:opacity-50"
        >
          {isLoadingMore ? "Loading..." : "Load more"}
        </button>
      )}
    </div>
  );
}
