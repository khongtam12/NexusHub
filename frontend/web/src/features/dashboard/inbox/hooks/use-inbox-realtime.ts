
import { useState, useEffect, useRef } from "react";
import { useWebSocket } from "@/hooks/use-websocket";
import { useSoundNotification } from "@/hooks/use-sound-notification";
import { useBrowserNotification } from "@/hooks/use-browser-notification";
import { useMessageToast } from "@/components/notifications/message-toast-provider";
import { shouldNotifyIncomingCustomer } from "@/components/notifications/incoming-customer-notification";
import { conversationService, ConversationListItem } from "@/services/conversation.service";
import { Attachment, Message } from "@/services/message.service";
import { CardChannel, InboxCategoryInfo } from "../types/inbox.types";
import { toCardChannel, reconcileConversationInVisibleList, conversationMatchesInboxView } from "../utils/inbox-helpers";
import type { ConversationSla } from "@/services/sla.service";
import { SLA_UPDATED_EVENT, type SlaUpdatedDetail } from "@/features/dashboard/slas/events";
import { pickUrgentTarget } from "@/features/dashboard/slas/utils/sla-state";
import type { Ticket } from "@/services/ticket.service";
import { dispatchTicketDeleted, dispatchTicketUpdated } from "@/features/dashboard/tickets/events";

interface UseInboxRealtimeOptions {
  userId: string;
  currentAgentId: string;
  selectedConvId: string;
  inboxView: InboxCategoryInfo;
  setMessages: React.Dispatch<React.SetStateAction<Message[]>>;
  realConversations: ConversationListItem[];
  setRealConversations: React.Dispatch<React.SetStateAction<ConversationListItem[]>>;
  setSelectedConversation: React.Dispatch<React.SetStateAction<any>>;
  setRealtimeRefreshKey: React.Dispatch<React.SetStateAction<number>>;
  handleSelectCard: (channel: CardChannel, convId: string) => void;
  presenceEnabled?: boolean;
}

export function useInboxRealtime({
  userId,
  currentAgentId,
  selectedConvId,
  inboxView,
  setMessages,
  realConversations,
  setRealConversations,
  setSelectedConversation,
  setRealtimeRefreshKey,
  handleSelectCard,
  presenceEnabled = true,
}: UseInboxRealtimeOptions) {
  const { playChime } = useSoundNotification();
  const { sendBrowserNotification } = useBrowserNotification();
  const { showToast } = useMessageToast();

  const [viewers, setViewers] = useState<string[]>([]);
  const [typers, setTypers] = useState<string[]>([]);
  const [aiProcessingStep, setAiProcessingStep] = useState<string | null>(null);
  const aiTakeoverRef = useRef<{ conversationId: string; blocked: boolean } | null>(null);
  const processedMessageEventsRef = useRef<Map<string, number>>(new Map());

  useEffect(() => {
    setViewers([]);
    setTypers([]);
    setAiProcessingStep(null);
  }, [selectedConvId, presenceEnabled]);

  const { sendCommand } = useWebSocket({
    userId,
    selectedConvId,
    onEvent: (payload) => {

      if (payload.type === "presence.updated") {
        if (!presenceEnabled) return;
        const viewersList = (payload.data?.viewers || []) as string[];
        setViewers(viewersList.filter((id) => id !== currentAgentId));
        return;
      }
      if (payload.type === "conversation.ai_availability") {
        const botHandling = payload.data?.botHandling;
        if (payload.scopeId === selectedConvId && typeof botHandling === "boolean") {
          aiTakeoverRef.current = { conversationId: selectedConvId, blocked: !botHandling };
          if (!botHandling) setAiProcessingStep(null);
        }
        return;
      }

      if (payload.type === "ai.process" && payload.data) {
        const targetId = payload.scopeId;
        if (targetId === selectedConvId) {
          if (aiTakeoverRef.current?.conversationId === targetId && aiTakeoverRef.current.blocked) return;
          const eventType = payload.data.type;
          if (eventType === "agent.started") {
            setAiProcessingStep("AI is analyzing the request...");
          } else if (eventType === "agent.processing.step") {
            const step = payload.data.step || "AI is processing...";
            setAiProcessingStep((previous) => previous === null ? null : step);
          } else if (eventType === "agent.completed" || eventType === "agent.failed") {
            setAiProcessingStep(null);
          }
        }
        return;
      }

      if (payload.type === "typing.started") {
        if (!presenceEnabled) return;
        const typingAgentId = payload.data?.agentId;
        if (typingAgentId && typingAgentId !== currentAgentId) {
          setTypers((prev) => {
            if (prev.includes(typingAgentId)) return prev;
            return [...prev, typingAgentId];
          });
        }
        return;
      }

      if (payload.type === "typing.stopped") {
        if (!presenceEnabled) return;
        const typingAgentId = payload.data?.agentId;
        if (typingAgentId) {
          setTypers((prev) => prev.filter((id) => id !== typingAgentId));
        }
        return;
      }

      if (payload.type === "message.created" && payload.data) {
        const incomingData = payload.data;
        const targetId = payload.scopeId || incomingData.conversationId || incomingData.conversation_id;
        const incomingMsgId = incomingData.messageId || incomingData.id;
        const dedupeKey = incomingMsgId
          ? `message:${incomingMsgId}`
          : `message:${targetId}:${incomingData.senderId || incomingData.sender_id || ""}:${incomingData.content || ""}:${payload.timestamp || ""}`;
        const nowMs = Date.now();
        processedMessageEventsRef.current.forEach((seenAt, key) => {
          if (nowMs - seenAt > 10000) {
            processedMessageEventsRef.current.delete(key);
          }
        });
        if (processedMessageEventsRef.current.has(dedupeKey)) {
          return;
        }
        processedMessageEventsRef.current.set(dedupeKey, nowMs);

        const senderType = incomingData.senderType || incomingData.sender_type || "CUSTOMER";
        const rawContent = incomingData.content || incomingData.text || "";
        const subject = typeof incomingData.subject === "string" ? incomingData.subject.trim() : "";
        const contentHtml = incomingData.contentHtml || incomingData.content_html || "";
        const attachments = (incomingData.attachments || []) as Attachment[];
        const hasAttachments = Array.isArray(attachments) && attachments.length > 0;
        const isAgentSender = senderType === "AGENT" || incomingData.senderId === userId;
        const nowIso = payload.timestamp || new Date().toISOString();
        const mentionedAgentIds = (incomingData.mentionedAgentIds || incomingData.mentionedAgentIDs || []) as string[];
        const msgType = incomingData.messageType || incomingData.message_type || (hasAttachments ? "MEDIA" : "TEXT");
        const isEmailMessage = msgType === "EMAIL";

        const messageContent =
          rawContent ||
          (hasAttachments
            ? attachments.some(
              (a) =>
                a.attachment_kind?.toLowerCase() === "sticker" ||
                a.file_name?.toLowerCase().includes("sticker")
            )
              ? "[Sticker]"
              : attachments.some(
                (a) =>
                  a.attachment_kind?.toLowerCase() === "audio" ||
                  a.mime_type?.startsWith("audio/") ||
                  /\.(mp3|m4a|ogg|wav)$/i.test(a.file_name || a.file_url || "")
              )
                ? "[Audio]"
                : attachments.some(
                  (a) =>
                    a.attachment_kind?.toLowerCase() === "video" ||
                    a.mime_type?.startsWith("video/") ||
                    /\.(mp4|webm|mov)$/i.test(a.file_name || a.file_url || "")
                )
                  ? "[Video]"
                  : attachments.some(
                    (a) =>
                      a.mime_type?.startsWith("image/") ||
                      /\.(png|jpg|jpeg|gif|webp)$/i.test(a.file_name || a.file_url || "")
                  )
                    ? "[Image]"
                    : "[Attachment]"
            : "");
        const conversationPreview =
          isEmailMessage && subject
            ? subject
            : messageContent;

        const isInternalMsg = Boolean(incomingData.isInternal || incomingData.is_internal);

        if (targetId === selectedConvId) {
          setMessages((prev) => {
            if (incomingMsgId && prev.some((m) => m.id === incomingMsgId)) {
              return prev;
            }

            return [
              ...prev,
              {
                id: incomingMsgId || `msg-${Date.now()}`,
                conversation_id: targetId,
                content: messageContent,
                content_html: contentHtml,
                sender_type: senderType,
                direction: (isInternalMsg || senderType === "SYSTEM")
                  ? "INTERNAL"
                  : (isAgentSender || senderType === "BOT")
                    ? "OUTBOUND"
                    : "INBOUND", sender_id: incomingData.senderId || "system",
                delivery_status: "SENT",
                sent_at: nowIso,
                message_type: msgType,
                attachments,
                payload: incomingData.payload,
                reply: incomingData.reply,
                is_internal: isInternalMsg,
              },
            ];
          });
        }

        setRealConversations((prevList) => {
          if (!prevList.some((c) => c.id === targetId)) {
            return prevList;
          }

          return reconcileConversationInVisibleList(prevList, targetId, inboxView, currentAgentId, (current) => {
            if (!current) return null;
            const isMentioningMe = isInternalMsg && mentionedAgentIds.includes(currentAgentId);
            const shouldUpdateContent = !inboxView.isMentions || isMentioningMe;
            return {
              ...current,
              lastMessageContent: shouldUpdateContent ? conversationPreview : current.lastMessageContent,
              lastMessageSentAt: nowIso,
              lastMessageSenderType: senderType,
              unreadCount:
                targetId === selectedConvId
                  ? 0
                  : inboxView.isMentions
                    ? (current.unreadCount || 0) + (isMentioningMe ? 1 : 0)
                    : (current.unreadCount || 0) + (senderType !== "AGENT" ? 1 : 0),
            };
          });
        });

        // If conversation is new and not in list yet, fetch item
        if (!realConversations.some((c) => c.id === targetId)) {
          conversationService.getConversationById(targetId).then((item) => {
            if (!item || !conversationMatchesInboxView(item, inboxView, currentAgentId)) return;

            setRealConversations((updatedList) =>
              reconcileConversationInVisibleList(updatedList, item.id, inboxView, currentAgentId, (current) => ({
                ...(current || item),
                ...item,
                lastMessageContent: conversationPreview,
                lastMessageSentAt: nowIso,
                lastMessageSenderType: senderType,
                unreadCount:
                  targetId === selectedConvId
                    ? 0
                    : Math.max(1, item.unreadCount || current?.unreadCount || 0),
              }))
            );
          });
        }

        if (targetId && shouldNotifyIncomingCustomer(incomingData, userId)) {
          playChime();

          const targetConv = realConversations.find(
            (c) => c.id === targetId || (targetId && c.id.toLowerCase() === targetId.toLowerCase())
          );
          const contactName = targetConv?.contactName || incomingData.senderName || "New customer";
          const messageSnippet = conversationPreview || rawContent || "New message";

          if (targetId !== selectedConvId || document.hidden) {
            showToast({
              conversationId: targetId,
              contactName,
              content: messageSnippet,
              channelType: incomingData.channelType || targetConv?.channelType,
            });

            sendBrowserNotification(
              `New message from ${contactName}`,
              {
                body: messageSnippet,
                tag: targetId,
              },
              () => {
                handleSelectCard(toCardChannel(incomingData.channelType || targetConv?.channelType), targetId);
              }
            );
          }
        }
      }

      if (payload.type === "conversation.updated" && payload.data) {
        const updatedData = payload.data;
        const targetConvId = payload.scopeId || updatedData.id || updatedData.conversationId;

        if (targetConvId) {
          setRealtimeRefreshKey((prev) => prev + 1);

          if (updatedData.eventName === "ticket.updated") {
            const ticket = updatedData.ticket as Ticket | null | undefined;
            if (ticket) dispatchTicketUpdated({ ...ticket, conversationId: ticket.conversationId || targetConvId });
            else dispatchTicketDeleted(targetConvId);
            return;
          }

          // SLA đổi (gắn, đạt, trễ hạn, gỡ): chỉ cập nhật badge và báo cho sidebar, không động tới thứ tự danh sách.
          if (updatedData.eventName === "sla.updated") {
            const sla = (updatedData.sla ?? null) as ConversationSla | null;
            const urgent = sla && !sla.removed ? pickUrgentTarget(sla.targets ?? []) : null;
            const summary = urgent
              ? { metric: urgent.metric, status: urgent.status, startedAt: urgent.startedAt, warnAt: urgent.warnAt, dueAt: urgent.dueAt }
              : null;
            setRealConversations((prev) =>
              prev.map((conversation) => (conversation.id === targetConvId ? { ...conversation, sla: summary } : conversation))
            );
            window.dispatchEvent(
              new CustomEvent<SlaUpdatedDetail>(SLA_UPDATED_EVENT, { detail: { conversationId: targetConvId, sla } })
            );
            return;
          }

          setRealConversations((prev) => {
            const current = prev.find((conversation) => conversation.id === targetConvId);
            if (!current) return prev;

            const next = {
              ...current,
              inboxId: updatedData.inboxId !== undefined ? updatedData.inboxId : current.inboxId,
              inboxName: updatedData.inboxName !== undefined ? updatedData.inboxName : current.inboxName,
              assignedAgentId:
                updatedData.assignedAgentId !== undefined ? updatedData.assignedAgentId : current.assignedAgentId,
              status: updatedData.status !== undefined ? updatedData.status : current.status,
              isSpam: updatedData.isSpam !== undefined ? updatedData.isSpam : current.isSpam,
              lastMessageContent:
                inboxView.isMentions
                  ? current.lastMessageContent
                  : (updatedData.lastMessageContent !== undefined ? updatedData.lastMessageContent : current.lastMessageContent),
              lastMessageSentAt:
                updatedData.lastMessageSentAt !== undefined ? updatedData.lastMessageSentAt : current.lastMessageSentAt,
              lastMessageSenderType:
                updatedData.lastMessageSenderType !== undefined
                  ? updatedData.lastMessageSenderType
                  : current.lastMessageSenderType,
              unreadCount: inboxView.isMentions
                ? current.unreadCount
                : (updatedData.unreadCount !== undefined ? updatedData.unreadCount : current.unreadCount),
            };

            // Reading a conversation must not change its activity order.
            if (updatedData.eventName === "read_state.changed") {
              return prev.map((conversation) =>
                conversation.id === targetConvId ? next : conversation
              );
            }

            return reconcileConversationInVisibleList(
              prev,
              targetConvId,
              inboxView,
              currentAgentId,
              () => next
            );
          });

          if (!realConversations.some((c) => c.id === targetConvId) && conversationMatchesInboxView(updatedData, inboxView, currentAgentId)) {
            conversationService.getConversationById(targetConvId).then((item) => {
              if (!item || !conversationMatchesInboxView(item, inboxView, currentAgentId)) return;

              setRealConversations((currentList) =>
                reconcileConversationInVisibleList(currentList, item.id, inboxView, currentAgentId, (current) => ({
                  ...(current || item),
                  ...item,
                }))
              );
            });
          }

          if (targetConvId === selectedConvId) {
            setSelectedConversation((prev: any) => {
              if (!prev) return prev;
              return {
                ...prev,
                inboxId: updatedData.inboxId !== undefined ? updatedData.inboxId : prev.inboxId,
                inboxName: updatedData.inboxName !== undefined ? updatedData.inboxName : prev.inboxName,
                assignedAgentId:
                  updatedData.assignedAgentId !== undefined ? updatedData.assignedAgentId : prev.assignedAgentId,
                status: updatedData.status !== undefined ? updatedData.status : prev.status,
              };
            });
          }
        }
      }

      if (payload.type === "message.reaction_updated" && payload.data) {
        const { messageId, reactions } = payload.data;
        setMessages((prev) =>
          prev.map((msg) =>
            msg.id === messageId ? { ...msg, reactions: reactions || [] } : msg
          )
        );
      }
      if (payload.type === "message.status_updated" && payload.data) {
        const { messageId, status } = payload.data;
        setMessages((prev) =>
          prev.map((msg) =>
            msg.id === messageId ? { ...msg, delivery_status: status as Message["delivery_status"] } : msg
          )
        );
      }
      if (payload.type === "mention.created" && payload.data) {
        const data = payload.data;
        const mentionedAgentId = payload.scopeId || data.mentionedAgentId;
        if (mentionedAgentId === currentAgentId) {
          playChime();
          showToast({
            conversationId: data.conversationId,
            contactName: data.contactName || "Bạn được @mention",
            content: data.preview || "Bạn vừa được nhắc đến trong ghi chú nội bộ",
            channelType: data.channelType,
          });

          if (inboxView.isMentions) {
            conversationService.getConversationById(data.conversationId).then((item) => {
              if (!item) return;
              setRealConversations((prev) => {
                if (prev.some((c) => c.id === item.id)) {
                  return prev.map((c) =>
                    c.id === item.id
                      ? {
                        ...c,
                        lastMessageContent: data.content || c.lastMessageContent,
                        unreadCount: (c.unreadCount || 0) + 1,
                      }
                      : c
                  );
                }
                const newItem: ConversationListItem = {
                  ...item,
                  lastMessageContent: data.content || item.lastMessageContent || "",
                  unreadCount: 1,
                };
                return [newItem, ...prev];
              });
            });
          }

          setRealtimeRefreshKey((prev) => prev + 1);
        }
      }

    },
  });

  return {
    viewers,
    typers,
    sendCommand,
    aiProcessingStep,
  };
}
