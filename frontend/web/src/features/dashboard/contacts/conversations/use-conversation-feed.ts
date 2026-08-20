import { useCallback, useEffect, useState } from "react";
import { useAuthStore } from "@/stores/auth-store";
import { useActiveWorkspace } from "@/hooks/use-active-workspace";
import { usePermissions } from "@/hooks/use-permissions";
import { conversationService, ConversationListItem, ConversationPageResult } from "@/services/conversation.service";

export type ConversationFeedTab = "active" | "resolved" | "spam";

const PAGE_SIZE = 20;

function matchesTab(conv: ConversationListItem, tab: ConversationFeedTab): boolean {
  const status = (conv.status || "").toUpperCase();
  const isSpam = Boolean(conv.isSpam) || status === "SPAM";
  if (tab === "spam") return isSpam;
  if (tab === "resolved") return status === "RESOLVED";
  return status !== "RESOLVED" && !isSpam;
}

export function useConversationFeed(tab: ConversationFeedTab) {
  const tenantId = useActiveWorkspace();
  const user = useAuthStore((state) => state.user);
  const currentAgentId = user?.agentId || user?.id || "";
  const { hasPermission } = usePermissions();

  // Only users with the same permission that gates the "Management" section in the Inbox sidebar
  // are allowed to call the tenant-wide endpoints — everyone else is limited to their own scope
  // (assigned to me / mentions), then filtered by tab client-side since the backend has no
  // "resolved/spam for a single agent" endpoint.
  const canViewTenantWide = hasPermission("inbox:view_management");
  const canViewAssignedToMe = hasPermission("inbox:view_assigned_to_me");

  const [conversations, setConversations] = useState<ConversationListItem[]>([]);
  const [totalElements, setTotalElements] = useState(0);
  const [page, setPage] = useState(0);
  const [hasMore, setHasMore] = useState(false);
  const [isLoading, setIsLoading] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);

  const fetchPage = useCallback(
    async (pageNum: number): Promise<{ conversations: ConversationListItem[]; hasMore: boolean; totalElements: number }> => {
      if (!tenantId) return { conversations: [], hasMore: false, totalElements: 0 };

      if (canViewTenantWide) {
        const fetcher =
          tab === "resolved"
            ? conversationService.getResolvedConversationsPaged
            : tab === "spam"
              ? conversationService.getSpamConversationsPaged
              : conversationService.getActiveConversationsPaged;
        const res: ConversationPageResult = await fetcher(tenantId, pageNum, PAGE_SIZE);
        return {
          conversations: res.conversations,
          hasMore: res.hasMore,
          totalElements: res.totalElements ?? res.conversations.length,
        };
      }

      const res: ConversationPageResult = canViewAssignedToMe
        ? await conversationService.getConversationsPaged(currentAgentId, pageNum, PAGE_SIZE)
        : await conversationService.getMentionedConversationsPaged(tenantId, currentAgentId, pageNum, PAGE_SIZE);

      const filtered = res.conversations.filter((c) => matchesTab(c, tab));
      return { conversations: filtered, hasMore: res.hasMore, totalElements: filtered.length };
    },
    [tenantId, currentAgentId, canViewTenantWide, canViewAssignedToMe, tab]
  );

  useEffect(() => {
    let isMounted = true;
    setIsLoading(true);
    fetchPage(0).then((res) => {
      if (!isMounted) return;
      setConversations(res.conversations);
      setHasMore(res.hasMore);
      setTotalElements(res.totalElements);
      setPage(0);
      setIsLoading(false);
    });
    return () => {
      isMounted = false;
    };
  }, [fetchPage]);

  const loadMore = useCallback(() => {
    if (isLoadingMore || !hasMore) return;
    setIsLoadingMore(true);
    const nextPage = page + 1;
    fetchPage(nextPage)
      .then((res) => {
        setConversations((prev) => {
          const existingIds = new Set(prev.map((c) => c.id));
          return [...prev, ...res.conversations.filter((c) => !existingIds.has(c.id))];
        });
        setHasMore(res.hasMore);
        setPage(nextPage);
      })
      .finally(() => setIsLoadingMore(false));
  }, [fetchPage, page, hasMore, isLoadingMore]);

  return { conversations, totalElements, isLoading, hasMore, isLoadingMore, loadMore };
}
