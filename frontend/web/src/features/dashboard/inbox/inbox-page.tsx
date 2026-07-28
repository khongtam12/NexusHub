"use client";

import { useEffect, useRef, useState } from "react";
import { messageService, Message } from "@/services/message.service";
import {
  conversationService,
  ConversationDetailItem,
  ConversationListItem,
} from "@/services/conversation.service";
import { useAuthStore } from "@/stores/auth-store";

import { InboxSidebar } from "./components/inbox-sidebar";
import { ConversationList, CardChannel } from "./components/conversation-list";
import { ChatStream } from "./components/chat-stream";
import { InboxDetailsSidebar } from "./components/inbox-details-sidebar";
import { useWebSocket } from "@/hooks/use-websocket";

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

function toCardChannel(channelType?: string): CardChannel {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") return "email";
  if (normalized === "whatsapp") return "whatsapp";
  if (normalized === "phone") return "phone";
  return "messenger";
}

export function InboxPageFeature() {
  const { user } = useAuthStore();
  const currentAgentId = user?.agentId || user?.id || "agent-777";

  const [selectedCard, setSelectedCard] = useState<CardChannel>("messenger");
  const [selectedConvId, setSelectedConvId] = useState<string>("conv-messenger");
  const [selectedConversation, setSelectedConversation] = useState<ConversationDetailItem | null>(null);
  const [inboxCategory, setInboxCategory] = useState("Your inbox");
  const [replyText, setReplyText] = useState("");
  const [detailsTab, setDetailsTab] = useState<"details" | "copilot">("details");

  const [realConversations, setRealConversations] = useState<ConversationListItem[]>([]);
  const [isLoadingConversations, setIsLoadingConversations] = useState(true);

  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoadingMessages, setIsLoadingMessages] = useState(true);
  const messagesEndRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    let isMounted = true;

    conversationService
      .getAllConversationsByAgentId(currentAgentId)
      .then((data) => {
        if (!isMounted) return;
        setRealConversations(data);

        if (data.length > 0) {
          const first = data[0];
          setSelectedConvId((prev) => (prev.startsWith("conv-") ? first.id : prev));
          setSelectedCard((prev) => (prev === "messenger" ? toCardChannel(first.channelType) : prev));
        }

        setIsLoadingConversations(false);
      })
      .catch(() => {
        if (isMounted) setIsLoadingConversations(false);
      });

    return () => {
      isMounted = false;
    };
  }, [currentAgentId]);

  useEffect(() => {
    let isMounted = true;

    if (!selectedConvId || selectedConvId.startsWith("conv-")) {
      return;
    }

    conversationService.getConversationById(selectedConvId).then((data) => {
      if (isMounted) {
        setSelectedConversation(data);
      }
    });

    return () => {
      isMounted = false;
    };
  }, [selectedConvId]);

  useEffect(() => {
    let isMounted = true;
    setIsLoadingMessages(true);

    const conversationId = selectedConvId || `conv-${selectedCard}`;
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
  }, [selectedCard, selectedConvId]);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
  }, [messages]);

  const handleSendMessage = async () => {
    if (!replyText.trim()) return;

    const textToSend = replyText;
    setReplyText("");

    const targetConvId = selectedConvId || `conv-${selectedCard}`;

    const newMsg = await messageService.sendMessage({
      conversation_id: targetConvId,
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: user?.id || "agent-current",
      sender_name: user?.name || "Tam Khong (Agent)",
      message_type: "TEXT",
      content: textToSend,
      delivery_status: "READ",
    });

    setMessages((prev) => [...prev, newMsg]);

    setRealConversations((prevList) => {
      if (prevList.length === 0) {
        return [
          {
            id: targetConvId,
            contactName: selectedConversation?.contactName || "Pham My D",
            channelType: selectedCard,
            lastMessageContent: textToSend,
            lastMessageSentAt: newMsg.sent_at || new Date().toISOString(),
            lastMessageSenderType: "AGENT",
            status: "AGENT_HANDLED",
          },
        ];
      }

      const targetId =
        selectedConvId && !selectedConvId.startsWith("conv-")
          ? selectedConvId
          : prevList[0]?.id;

      return prevList.map((conv) =>
        conv.id === targetId || conv.id === targetConvId
          ? {
              ...conv,
              lastMessageContent: textToSend,
              lastMessageSentAt: newMsg.sent_at || new Date().toISOString(),
              lastMessageSenderType: "AGENT",
            }
          : conv
      );
    });
  };

  const handleSelectCard = (channel: CardChannel, convId: string) => {
    if (selectedConvId === convId) return; // Tránh bấm lại cuộc trò chuyện cũ gây kẹt loading
    setSelectedCard(channel);
    setSelectedConvId(convId);
    setSelectedConversation(null);
    setMessages([]);
  };

  useWebSocket({
    userId: user?.id,
    selectedConvId,
    onEvent: (payload) => {
      console.log("📥 [InboxPage] Realtime Event Received:", payload);
      if (payload.type === "message.created" && payload.data) {
        const incomingData = payload.data;
        // A. Cập nhật mảng tin nhắn nếu đang chọn đúng cuộc hội thoại
        if (payload.scopeId === selectedConvId || selectedConvId.startsWith("conv-")) {
          setMessages((prev) => {
            if (prev.some((m) => m.id === incomingData.messageId)) return prev;
            return [
              ...prev,
              {
                id: incomingData.messageId || `msg-${Date.now()}`,
                conversation_id: incomingData.conversationId,
                content: incomingData.content,
                sender_type: incomingData.senderType,
                direction: incomingData.senderType === "AGENT" ? "OUTBOUND" : "INBOUND",
                sender_id: incomingData.senderId || "system",
                delivery_status: "SENT",
                sent_at: payload.timestamp || new Date().toISOString(),
                message_type: "TEXT",
              },
            ];
          });
        }
        // B. Cập nhật lastMessage danh sách bên trái
        setRealConversations((prevList) => {
          const targetId =
            payload.scopeId && !payload.scopeId.startsWith("conv-")
              ? payload.scopeId
              : prevList[0]?.id;

          return prevList.map((conv) =>
            conv.id === targetId || conv.id === payload.scopeId
              ? {
                  ...conv,
                  lastMessageContent: incomingData.content,
                  lastMessageSentAt: payload.timestamp || new Date().toISOString(),
                  lastMessageSenderType: incomingData.senderType,
                }
              : conv
          );
        });
      }
    },
  });
  return (
    <div className="flex flex-col h-full w-full overflow-hidden bg-[#090a0d] text-white">
      <div className="grid h-full min-h-0 w-full flex-1 grid-cols-1 divide-x divide-white/5 lg:grid-cols-[240px_300px_1fr_280px]">
        <InboxSidebar inboxCategory={inboxCategory} onSelectCategory={setInboxCategory} />

        <ConversationList
          user={user}
          selectedCard={selectedCard}
          selectedConvId={selectedConvId}
          conversations={realConversations}
          isLoading={isLoadingConversations}
          onSelectCard={handleSelectCard}
          formatTimestamp={formatTimestamp}
        />

        <ChatStream
          selectedCard={selectedCard}
          selectedConversation={selectedConversation}
          messages={messages}
          isLoadingMessages={isLoadingMessages}
          replyText={replyText}
          onChangeReplyText={setReplyText}
          onSendMessage={handleSendMessage}
          messagesEndRef={messagesEndRef}
          formatTimestamp={formatTimestamp}
        />

        <InboxDetailsSidebar
          detailsTab={detailsTab}
          onSelectTab={setDetailsTab}
          selectedCard={selectedCard}
          selectedConversation={selectedConversation}
        />
      </div>
    </div>
  );
}
