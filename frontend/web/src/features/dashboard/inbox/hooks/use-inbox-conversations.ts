import { useState, useEffect, useCallback, useMemo } from "react";
import {
  conversationService,
  ConversationDetailItem,
  ConversationListItem,
  ConversationPageResult,
  type ChannelViewKey,
} from "@/services/conversation.service";
import { CardChannel, InboxCategory, InboxCategoryInfo } from "../types/inbox.types";
import {
  toCardChannel,
  reconcileConversationInVisibleList,
  isComingSoonCategory,
  CHANNEL_VIEW_TYPES,
  sortConversationsByLastActivity,
  keepsServerOrder,
} from "../utils/inbox-helpers";
import { toast } from "@/components/ui/toast";
import { DEFAULT_TICKET_FILTERS, toTicketSummary, type TicketListFilters } from "@/services/ticket.service";
import { TICKET_UPDATED_EVENT, type TicketUpdatedDetail } from "@/features/dashboard/tickets/events";

const PAGE_SIZE = 15;

interface FetchContext {
  tenantId: string;
  currentAgentId: string;
  ticketFilters: TicketListFilters;
}

function fetchConversationPage(
  category: InboxCategory,
  page: number,
  { tenantId, currentAgentId, ticketFilters }: FetchContext
): Promise<ConversationPageResult> {
  if (category.kind === "team") {
    return conversationService.getConversationsByInboxPaged(category.id, tenantId, page, PAGE_SIZE);
  }
  if (isComingSoonCategory(category)) {
    return Promise.resolve({ conversations: [], hasMore: false, page: 0 });
  }
  if (category.id in CHANNEL_VIEW_TYPES) {
    return conversationService.getChannelViewConversationsPaged(
      category.id as ChannelViewKey,
      currentAgentId,
      page,
      PAGE_SIZE
    );
  }
  if (category.id === "tickets") {
    return conversationService.getTicketConversationsPaged(ticketFilters, page, PAGE_SIZE);
  }
  if (category.id === "needs_teammate_input") {
    return conversationService.getServiceQueueViewConversationsPaged("needs-input", page, PAGE_SIZE);
  }
  if (category.id === "escalated_handoff") {
    return conversationService.getServiceQueueViewConversationsPaged("escalated", page, PAGE_SIZE);
  }
  if (tenantId) {
    switch (category.id) {
      case "mentions":
        return conversationService.getMentionedConversationsPaged(tenantId, currentAgentId, page, PAGE_SIZE);
      case "unassigned":
        return conversationService.getUnassignedConversationsPaged(tenantId, page, PAGE_SIZE);
      case "resolved":
        return conversationService.getResolvedConversationsPaged(tenantId, page, PAGE_SIZE);
      case "spam":
        return conversationService.getSpamConversationsPaged(tenantId, page, PAGE_SIZE);
      case "all_conversations":
        return conversationService.getActiveConversationsPaged(tenantId, page, PAGE_SIZE);
      case "sla_warning":
        return conversationService.getSlaWarningConversationsPaged(tenantId, page, PAGE_SIZE);
    }
  }
  return conversationService.getConversationsPaged(currentAgentId, page, PAGE_SIZE);
}
interface UseInboxConversationsOptions {
  inboxCategory: InboxCategory;
  inboxView: InboxCategoryInfo;
  currentAgentId: string;
  tenantId: string;
  deepLinkConversationId?: string | null;
  onDeepLinkApplied?: () => void;
  ticketFilters?: TicketListFilters;
}

export function useInboxConversations({
  inboxCategory,
  inboxView,
  currentAgentId,
  tenantId,
  deepLinkConversationId,
  onDeepLinkApplied,
  ticketFilters = DEFAULT_TICKET_FILTERS,
}: UseInboxConversationsOptions) {
  const [selectedCard, setSelectedCard] = useState<CardChannel>("messenger");
  const [selectedConvId, setSelectedConvId] = useState<string>("");
  const [selectedConversation, setSelectedConversation] = useState<ConversationDetailItem | null>(null);

  const [realConversations, setRealConversations] = useState<ConversationListItem[]>([]);
  const [isLoadingConversations, setIsLoadingConversations] = useState(true);
  const [convPage, setConvPage] = useState(0);
  const [convHasMore, setConvHasMore] = useState(false);
  const [isLoadingMoreConvs, setIsLoadingMoreConvs] = useState(false);
  const [realtimeRefreshKey, setRealtimeRefreshKey] = useState(0);
  const isTicketsView = inboxCategory.kind === "preset" && inboxCategory.id === "tickets";

  // Fetch initial conversations list when category, agentId, or tenantId changes
  useEffect(() => {
    let isMounted = true;
    setIsLoadingConversations(true);
    setSelectedConvId("");
    setSelectedConversation(null);

    fetchConversationPage(inboxCategory, 0, { tenantId, currentAgentId, ticketFilters })
      .then((res) => {
        if (!isMounted) return;
        const conversations = res.conversations || [];
        const orderedConversations = keepsServerOrder(inboxView)
          ? conversations
          : sortConversationsByLastActivity(conversations);
        setRealConversations(orderedConversations);
        setConvHasMore(res.hasMore);
        setConvPage(0);

        if (orderedConversations.length > 0) {
          if (inboxView.isAssignedToMe) {
            const first = orderedConversations[0];
            setSelectedCard(toCardChannel(first.channelType));
            setSelectedConvId(first.id);
          }
        } else {
          setRealConversations([]);
        }

        setIsLoadingConversations(false);
      })
      .catch(() => {
        if (isMounted) setIsLoadingConversations(false);
      });

    return () => {
      isMounted = false;
    };
  }, [currentAgentId, tenantId, inboxCategory, ticketFilters]);

  useEffect(() => {
    const handler = (event: Event) => {
      const detail = (event as CustomEvent<TicketUpdatedDetail>).detail;
      if (!detail?.conversationId) return;
      const summary = detail.ticket ? toTicketSummary(detail.ticket) : null;
      setRealConversations((prev) =>
        !summary && isTicketsView
          ? prev.filter((conversation) => conversation.id !== detail.conversationId)
          : prev.map((conversation) => (conversation.id === detail.conversationId ? { ...conversation, ticket: summary } : conversation))
      );
      setSelectedConversation((prev) => (prev && prev.id === detail.conversationId ? { ...prev, ticket: summary } : prev));
    };
    window.addEventListener(TICKET_UPDATED_EVENT, handler);
    return () => window.removeEventListener(TICKET_UPDATED_EVENT, handler);
  }, [isTicketsView]);

  // Apply an incoming deep link (?conversationId=... from the Conversations notification feed).
  // Runs independently of the category/list effect above so it also works when this page is
  // already mounted and the user clicks a new notification without the category changing.
  useEffect(() => {
    if (!deepLinkConversationId) return;
    const target = realConversations.find((c) => c.id === deepLinkConversationId);
    setSelectedCard(toCardChannel(target?.channelType));
    setSelectedConvId(deepLinkConversationId);
    onDeepLinkApplied?.();
    // Intentionally excludes realConversations: only deepLinkConversationId/onDeepLinkApplied
    // should re-trigger this — the current list is read as of whenever the id arrives.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [deepLinkConversationId, onDeepLinkApplied]);

  // Fetch detail for selected conversation
  useEffect(() => {
    let isMounted = true;

    if (!selectedConvId || selectedConvId.startsWith("conv-")) {
      return;
    }

    conversationService.getConversationById(selectedConvId).then((data) => {
      if (isMounted) {
        setSelectedConversation(data);
        if (data?.channelType) {
          setSelectedCard(toCardChannel(data.channelType));
        }
      }
    });

    return () => {
      isMounted = false;
    };
  }, [selectedConvId]);

  const activeConversation = useMemo(() => {
    const found = realConversations.find((c) => c.id === selectedConvId);
    if (!selectedConversation) return found || null;
    if (!found) return selectedConversation;
    return {
      ...selectedConversation,
      ...found,
      selfAssignOnReply: selectedConversation.selfAssignOnReply,
      presenceEnabled: selectedConversation.presenceEnabled,
      ticket: found.ticket ?? selectedConversation.ticket,
    } as ConversationDetailItem;
  }, [realConversations, selectedConvId, selectedConversation]);

  const handleSelectCard = useCallback((channel: CardChannel, convId: string) => {
    if (selectedConvId === convId) return;
    setSelectedCard(channel);
    setSelectedConvId(convId);
    setSelectedConversation(null);

    const targetConv = realConversations.find((c) => c.id === convId);
    const isAssignee = targetConv?.assignedAgentId === currentAgentId;
    const isUnassigned = !targetConv?.assignedAgentId;
    const isUnread = (targetConv?.unreadCount ?? 0) > 0;
    if ((isAssignee || isUnassigned) && isUnread) {
      setRealConversations((prev) =>
        prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c))
      );
      conversationService.markAsRead(convId).catch((err) => {
        console.error("Failed to mark conversation as read:", err);
      });
    }

    if (currentAgentId) {
      conversationService.markConversationMentionsAsRead(convId, currentAgentId).catch((err) => {
        console.error("Failed to mark mentions as read:", err);
      });
    }
  }, [selectedConvId, realConversations, currentAgentId]);

  const handleMarkAsRead = useCallback((convId: string) => {
    const targetConv = realConversations.find((conversation) => conversation.id === convId);
    if ((targetConv?.unreadCount ?? 0) <= 0) return;

    setRealConversations((prev) =>
      prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c))
    );

    conversationService.markAsRead(convId).catch((err) => {
      console.error("Failed to mark as read:", err);
    });
  }, [realConversations]);

  const handleMarkAsUnread = useCallback((convId: string) => {
    setRealConversations((prev) =>
      prev.map((c) => (c.id === convId ? { ...c, unreadCount: 1 } : c))
    );

    conversationService.markAsUnread(convId).catch((err) => {
      console.error("Failed to mark as unread:", err);
    });
  }, []);

  const handleLoadMoreConversations = useCallback(async () => {
    if (isLoadingMoreConvs || !convHasMore) return;
    setIsLoadingMoreConvs(true);
    const nextPage = convPage + 1;
    try {
      const res = await fetchConversationPage(inboxCategory, nextPage, { tenantId, currentAgentId, ticketFilters });

      setRealConversations((prev) => {
        const existingIds = new Set(prev.map((c) => c.id));
        const newConvs = res.conversations.filter((c: ConversationListItem) => !existingIds.has(c.id));
        const merged = [...prev, ...newConvs];
        return keepsServerOrder(inboxView) ? merged : sortConversationsByLastActivity(merged);
      });
      setConvHasMore(res.hasMore);
      setConvPage(nextPage);
    } catch {
      // Ignore
    } finally {
      setIsLoadingMoreConvs(false);
    }
  }, [isLoadingMoreConvs, convHasMore, convPage, currentAgentId, tenantId, inboxCategory, inboxView, ticketFilters]);

  /** Trả true nếu assign thành công. */
  const handleAssignAgent = useCallback(async (targetAgentId: string | null, options?: { silent?: boolean }): Promise<boolean> => {
    if (!selectedConvId) return false;
    const currentConv = realConversations.find(c => c.id === selectedConvId);
    const version = currentConv?.version;

    try {
      const updated = await conversationService.assignAgent(selectedConvId, targetAgentId, version);
      if (updated) {
        setRealConversations((prev) =>
          reconcileConversationInVisibleList(prev, selectedConvId, inboxView, currentAgentId, (current) =>
            current
              ? {
                ...current,
                assignedAgentId: targetAgentId || undefined,
                status: updated.status || current.status,
                version: updated.version,
              }
              : null
          )
        );
        setRealtimeRefreshKey((prev) => prev + 1);
        if (!options?.silent) toast.success("Conversation assignment updated successfully!");
        return true;
      }
      return false;
    } catch (err: any) {
      const errMsg = err?.data?.message || err?.message || "This conversation has already been taken by another teammate.";
      toast.error(errMsg);
      // Buộc refresh lại danh sách để đồng bộ trạng thái mới nhất từ server
      setRealtimeRefreshKey((prev) => prev + 1);
      return false;
    }
  }, [selectedConvId, inboxView, currentAgentId, realConversations]);

  /** Trả true nếu đổi team inbox thành công. */
  const handleChangeTeamInbox = useCallback(async (targetInboxId: string): Promise<boolean> => {
    if (!selectedConvId) return false;
    let updated: Awaited<ReturnType<typeof conversationService.changeConversationInbox>>;
    try {
      updated = await conversationService.changeConversationInbox(selectedConvId, targetInboxId);
    } catch (err) {
      const data = (err as { data?: { message?: string } })?.data;
      toast.error(data?.message || (err instanceof Error ? err.message : "") || "Could not move the conversation to this team inbox.");
      return false;
    }
    if (updated) {
      setRealConversations((prev) => {
        return reconcileConversationInVisibleList(prev, selectedConvId, inboxView, currentAgentId, (current) =>
          current
            ? {
              ...current,
              inboxId: targetInboxId,
              inboxName: updated.inboxName,
              assignedAgentId: updated.assignedAgentId,
              status: updated.status || current.status,
              isSpam: updated.isSpam,
            }
            : null
        );
      });
      setSelectedConversation(updated);
      setRealtimeRefreshKey((prev) => prev + 1);
    }
    return !!updated;
  }, [selectedConvId, inboxView, currentAgentId]);

  return {
    selectedCard,
    setSelectedCard,
    selectedConvId,
    setSelectedConvId,
    selectedConversation,
    setSelectedConversation,
    activeConversation,
    realConversations,
    setRealConversations,
    isLoadingConversations,
    convHasMore,
    isLoadingMoreConvs,
    realtimeRefreshKey,
    setRealtimeRefreshKey,
    handleSelectCard,
    handleMarkAsRead,
    handleMarkAsUnread,
    handleLoadMoreConversations,
    handleAssignAgent,
    handleChangeTeamInbox,
  };
}
