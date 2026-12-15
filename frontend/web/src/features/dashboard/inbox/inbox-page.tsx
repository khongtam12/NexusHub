"use client";

import { useState, useMemo, useEffect, useCallback } from "react";
import { useRouter, useSearchParams } from "next/navigation";
import { useAuthStore } from "@/stores/auth-store";
import { useBrowserNotification } from "@/hooks/use-browser-notification";
import { useWorkspaceTimezone } from "@/hooks/use-workspace-settings";
import { formatInboxTimestamp } from "@/utils/workspace-time";
import { toast } from "@/components/ui/toast";
import type { CopilotDraftInsertion } from "@/services/knowledge-copilot.service";

import { InboxSidebar } from "./components/inbox-sidebar";
import { ConversationList } from "./components/conversation-list";
import { ChatStream } from "./components/chat/chat-stream";
import { InboxDetailsSidebar } from "./components/inbox-details-sidebar";
import { NotificationBanner } from "./components/notification-banner";

import { useInboxCategory } from "./hooks/use-inbox-category";
import { useInboxConversations } from "./hooks/use-inbox-conversations";
import { useInboxMessages } from "./hooks/use-inbox-messages";
import { useInboxRealtime } from "./hooks/use-inbox-realtime";

import {
  getInboxCategoryInfo,
  getInboxCategoryLabel,
  toCardChannel,
} from "./utils/inbox-helpers";
import { TicketFilters } from "@/features/dashboard/tickets/components/ticket-filters";
import {
  DEFAULT_TICKET_FILTERS,
  type TicketListFilters,
} from "@/services/ticket.service";

function InboxPageContent() {
  const timezone = useWorkspaceTimezone();
  const formatTimestamp = useCallback(
    (value?: string) => formatInboxTimestamp(value, timezone),
    [timezone],
  );
  const { user } = useAuthStore();
  const currentAgentId = user?.agentId || user?.id || "";
  const [storedWorkspaceId, setStoredWorkspaceId] = useState<string>(() =>
    typeof window !== "undefined"
      ? localStorage.getItem("activeWorkspaceId") || ""
      : "",
  );

  useEffect(() => {
    const syncWorkspace = () => {
      setStoredWorkspaceId(localStorage.getItem("activeWorkspaceId") || "");
    };
    window.addEventListener("workspace-changed", syncWorkspace);
    window.addEventListener("storage", syncWorkspace);
    return () => {
      window.removeEventListener("workspace-changed", syncWorkspace);
      window.removeEventListener("storage", syncWorkspace);
    };
  }, []);

  // Prefer activeWorkspaceId (same source as X-Tenant-Id header) so URL and header never mismatch
  const tenantId = storedWorkspaceId || user?.lastActiveTenantId || "";

  const { permission, requestPermission } = useBrowserNotification();

  useEffect(() => {
    requestPermission();
  }, [requestPermission]);

  // Deep-link: open the right conversation when navigated here with ?conversationId=... (e.g.
  // from the "Conversations" notification feed in Contacts). Read reactively (not just on mount)
  // because Next.js reuses this component across client-side navigations to the same route, so a
  // second visit with a different conversationId would otherwise never be picked up.
  const router = useRouter();
  const searchParams = useSearchParams();
  const [dismissedDeepLinkId, setDismissedDeepLinkId] = useState<string | null>(
    null,
  );
  const rawDeepLinkId = searchParams.get("conversationId");
  const deepLinkConversationId =
    rawDeepLinkId && rawDeepLinkId !== dismissedDeepLinkId
      ? rawDeepLinkId
      : null;
  const handleDeepLinkApplied = useCallback(() => {
    setDismissedDeepLinkId(rawDeepLinkId);
    router.replace("/dashboard/inbox", { scroll: false });
  }, [rawDeepLinkId, router]);

  // 1. Category & View State
  const { inboxCategory, setInboxCategory } = useInboxCategory();
  const inboxView = useMemo(
    () => getInboxCategoryInfo(inboxCategory),
    [inboxCategory],
  );
  const [ticketFilters, setTicketFilters] = useState<TicketListFilters>(
    DEFAULT_TICKET_FILTERS,
  );

  // 2. Conversations State & Logic
  const {
    selectedCard,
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
  } = useInboxConversations({
    inboxCategory,
    inboxView,
    currentAgentId,
    tenantId,
    deepLinkConversationId,
    onDeepLinkApplied: handleDeepLinkApplied,
    ticketFilters,
  });

  // 3. Messages State & Logic
  const {
    replyText,
    setReplyText,
    messages,
    setMessages,
    isLoadingMessages,
    isLoadingMore,
    hasMore,
    replyingToMessage,
    setReplyingToMessage,
    highlightedMessageId,
    messagesEndRef,
    topSentinelRef,
    scrollContainerRef,
    handleSendMessage,
    handleToggleReaction,
    handleJumpToQuotedMessage,
    emailReplyTarget,
    onReplyEmailMessage,
    onCancelEmailReply,
  } = useInboxMessages({
    tenantId,
    formatTimestamp,
    selectedConvId,
    selectedConversation,
    user,
    currentAgentId,
    setRealConversations,
    setSelectedConversation,
    setSelectedConvId,
  });

  const composerScope = JSON.stringify([tenantId, user?.id, selectedConvId]);
  const [emailCopilotDraft, setEmailCopilotDraft] = useState<(CopilotDraftInsertion & { scope: string }) | null>(null);
  const consumeCopilotDraft = useCallback((id: string) => {
    setEmailCopilotDraft((draft) => draft?.id === id ? null : draft);
  }, []);
  const insertCopilotDraft = (text: string) => {
    if (!selectedConvId || activeConversation?.id !== selectedConvId) return;
    if (activeConversation.channelType?.toUpperCase() === "EMAIL") {
      setEmailCopilotDraft({ id: crypto.randomUUID(), text, scope: composerScope });
      return;
    }
    if (replyText.trim()) {
      toast.error("Ô soạn đang có nội dung. Hãy dùng nút sao chép nếu bạn muốn giữ bản nháp hiện tại.");
      return;
    }
    setReplyText(text);
  };

  const { viewers, typers, sendCommand, aiProcessingStep } = useInboxRealtime({
    userId: currentAgentId,
    currentAgentId,
    selectedConvId,
    inboxView,
    setMessages,
    realConversations,
    setRealConversations,
    setSelectedConversation,
    setRealtimeRefreshKey,
    handleSelectCard,
    presenceEnabled: activeConversation?.presenceEnabled ?? true,
  });

  // 5. UI Layout States (Resize & Panel Toggles)
  const [detailsTab, setDetailsTab] = useState<"details" | "copilot">(
    "details",
  );
  const [detailsWidth, setDetailsWidth] = useState<number>(268);
  const [isResizingDetails, setIsResizingDetails] = useState<boolean>(false);
  const [isSidebarOpen, setIsSidebarOpen] = useState<boolean>(true);
  const [isDetailsOpen, setIsDetailsOpen] = useState<boolean>(true);
  const inboxViewTitle = useMemo(
    () => getInboxCategoryLabel(inboxCategory),
    [inboxCategory],
  );
  const gridTemplateColumns = useMemo(
    () =>
      [
        isSidebarOpen ? "200px" : null,
        "248px",
        "1fr",
        isDetailsOpen ? `${detailsWidth}px` : null,
      ]
        .filter(Boolean)
        .join(" "),
    [isSidebarOpen, isDetailsOpen, detailsWidth],
  );
  const handleMouseDownDetailsResize = (e: React.MouseEvent) => {
    e.preventDefault();
    setIsResizingDetails(true);

    const handleMouseMove = (moveEvent: MouseEvent) => {
      const newWidth = window.innerWidth - moveEvent.clientX;
      const clamped = Math.max(200, Math.min(600, newWidth));
      setDetailsWidth(clamped);
    };

    const handleMouseUp = () => {
      setIsResizingDetails(false);
      document.removeEventListener("mousemove", handleMouseMove);
      document.removeEventListener("mouseup", handleMouseUp);
    };

    document.addEventListener("mousemove", handleMouseMove);
    document.addEventListener("mouseup", handleMouseUp);
  };

  return (
    <div className="flex flex-col h-full w-full overflow-hidden bg-[#0D1017] text-slate-100">
      <NotificationBanner
        permission={permission}
        onRequestPermission={requestPermission}
      />

      <div
        className={`grid h-full min-h-0 w-full flex-1 divide-x divide-white/[0.06] overflow-hidden ${
          isResizingDetails ? "select-none cursor-col-resize" : ""
        }`}
        style={{ gridTemplateColumns }}
      >
        {isSidebarOpen && (
          <InboxSidebar
            inboxCategory={inboxCategory}
            onSelectCategory={setInboxCategory}
            user={user || undefined}
            realtimeRefreshKey={realtimeRefreshKey}
            onCollapse={() => setIsSidebarOpen(false)}
          />
        )}

        <ConversationList
          user={user}
          title={inboxViewTitle}
          isSidebarOpen={isSidebarOpen}
          onToggleSidebar={() => setIsSidebarOpen((v) => !v)}
          selectedCard={selectedCard}
          selectedConvId={selectedConvId}
          conversations={realConversations}
          isLoading={isLoadingConversations}
          hasMore={convHasMore}
          isLoadingMore={isLoadingMoreConvs}
          onLoadMore={handleLoadMoreConversations}
          onSelectCard={handleSelectCard}
          onMarkAsRead={handleMarkAsRead}
          onMarkAsUnread={handleMarkAsUnread}
          formatTimestamp={formatTimestamp}
          headerSlot={
            inboxView.isTickets ? (
              <TicketFilters
                value={ticketFilters}
                onChange={setTicketFilters}
              />
            ) : undefined
          }
        />

        <ChatStream
          key={tenantId}
          onStatusChanged={(id, status) => {
            setSelectedConversation((prev) =>
              prev?.id === id ? { ...prev, status } : prev,
            );
            setRealConversations((prev) =>
              prev.map((item) => (item.id === id ? { ...item, status } : item)),
            );
          }}
          onAssignAgent={handleAssignAgent}
          onChangeTeamInbox={handleChangeTeamInbox}
          isDetailsOpen={isDetailsOpen}
          onToggleDetails={() => setIsDetailsOpen((v) => !v)}
          selectedCard={selectedCard}
          selectedConvId={selectedConvId}
          selectedConversation={activeConversation}
          messages={messages}
          isLoadingMessages={isLoadingMessages}
          isLoadingMore={isLoadingMore}
          hasMore={hasMore}
          replyText={replyText}
          onChangeReplyText={setReplyText}
          onSendMessage={handleSendMessage}
          messagesEndRef={messagesEndRef}
          scrollContainerRef={scrollContainerRef}
          topSentinelRef={topSentinelRef}
          formatTimestamp={formatTimestamp}
          onToggleReaction={handleToggleReaction}
          onReplyMessage={(msg) => setReplyingToMessage(msg)}
          onSelectQuotedMessage={handleJumpToQuotedMessage}
          highlightedMessageId={highlightedMessageId}
          replyingToMessage={replyingToMessage}
          onCancelReply={() => setReplyingToMessage(null)}
          currentUserId={currentAgentId}
          tenantId={tenantId}
          currentUserRole={user?.tenantRole}
          viewers={viewers}
          typers={typers}
          sendCommand={sendCommand}
          presenceEnabled={activeConversation?.presenceEnabled ?? true}
          aiProcessingStep={aiProcessingStep}
          emailReplyTarget={emailReplyTarget}
          onReplyEmailMessage={onReplyEmailMessage}
          onCancelEmailReply={onCancelEmailReply}
          copilotEmailDraft={emailCopilotDraft?.scope === composerScope ? emailCopilotDraft : undefined}
          onConsumeCopilotDraft={consumeCopilotDraft}
        />

        {isDetailsOpen && (
          <InboxDetailsSidebar
            detailsTab={detailsTab}
            onSelectTab={setDetailsTab}
            selectedConversation={activeConversation}
            currentUserId={user?.id || currentAgentId}
            tenantId={tenantId}
            onInsertCopilotDraft={insertCopilotDraft}
            onSelectCopilotMessage={handleJumpToQuotedMessage}
            onAssignAgent={handleAssignAgent}
            onChangeTeamInbox={handleChangeTeamInbox}
            onSelectConversation={(conversation) =>
              handleSelectCard(
                toCardChannel(conversation.channelType),
                conversation.id,
              )
            }
            onMouseDownResize={handleMouseDownDetailsResize}
            style={{ width: `${detailsWidth}px` }}
          />
        )}
      </div>
    </div>
  );
}

export function InboxPageFeature() {
  return <InboxPageContent />;
}
