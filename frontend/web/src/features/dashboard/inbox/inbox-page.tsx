"use client";

import { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { messageService, Message, Attachment } from "@/services/message.service";
import { storageService } from "@/services/storage.service";
import {
  conversationService,
  ConversationDetailItem,
  ConversationListItem,
  ConversationPageResult,
} from "@/services/conversation.service";
import { useAuthStore } from "@/stores/auth-store";

import { InboxSidebar } from "./components/inbox-sidebar";
import { ConversationList, CardChannel } from "./components/conversation-list";
import { ChatStream } from "./components/chat-stream";
import { InboxDetailsSidebar } from "./components/inbox-details-sidebar";
import { ImageModal } from "./components/image-modal";
import { useWebSocket } from "@/hooks/use-websocket";
import { useSoundNotification } from "@/hooks/use-sound-notification";
import { useBrowserNotification } from "@/hooks/use-browser-notification";
import { MessageToastProvider, useMessageToast } from "@/components/notifications/message-toast-provider";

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

function InboxPageContent() {
  const { user } = useAuthStore();
  const currentAgentId = user?.agentId || user?.id || "agent-777";

  const { isMuted, toggleMute, playChime } = useSoundNotification();
  const { permission, isPermissionGranted, requestPermission, sendBrowserNotification } = useBrowserNotification();
  const { showToast } = useMessageToast();

  useEffect(() => {
    requestPermission();
  }, [requestPermission]);

  const [selectedCard, setSelectedCard] = useState<CardChannel>("messenger");
  const [selectedConvId, setSelectedConvId] = useState<string>("conv-messenger");
  const [selectedConversation, setSelectedConversation] = useState<ConversationDetailItem | null>(null);

  const [inboxCategory, setInboxCategoryState] = useState<string>(() => {
    if (typeof window !== "undefined") {
      try {
        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        const primary = localStorage.getItem(`nexushub:active-inbox-category:${workspaceId}`);
        const legacy = localStorage.getItem("nexushub:inbox-category");
        if (primary) return primary;
        if (legacy) return legacy;
      } catch {
        // Fallback to default
      }
    }
    return "Your inbox";
  });

  const setInboxCategory = useCallback((category: string) => {
    setInboxCategoryState(category);
    if (typeof window !== "undefined") {
      try {
        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        localStorage.setItem(`nexushub:active-inbox-category:${workspaceId}`, category);

        // Dọn dẹp tất cả các key cũ thừa thãi trong LocalStorage
        localStorage.removeItem("nexushub:inbox-category");
        Object.keys(localStorage).forEach((k) => {
          if (k.startsWith("nexushub:inbox-category")) {
            localStorage.removeItem(k);
          }
        });
      } catch {
        // Ignore storage error
      }
    }
  }, []);

  // Dọn dẹp tự động các key rác cũ trong LocalStorage khi mount
  useEffect(() => {
    if (typeof window !== "undefined") {
      try {
        const workspaceId = localStorage.getItem("activeWorkspaceId") || "global";
        const primary = localStorage.getItem(`nexushub:active-inbox-category:${workspaceId}`);
        const legacy = localStorage.getItem("nexushub:inbox-category");

        if (!primary && legacy) {
          localStorage.setItem(`nexushub:active-inbox-category:${workspaceId}`, legacy);
        }

        localStorage.removeItem("nexushub:inbox-category");
        Object.keys(localStorage).forEach((k) => {
          if (k.startsWith("nexushub:inbox-category")) {
            localStorage.removeItem(k);
          }
        });
      } catch {
        // Ignore
      }
    }
  }, []);

  const [replyText, setReplyText] = useState("");
  const [detailsTab, setDetailsTab] = useState<"details" | "copilot">("details");

  const [realConversations, setRealConversations] = useState<ConversationListItem[]>([]);
  const [isLoadingConversations, setIsLoadingConversations] = useState(true);
  const [convPage, setConvPage] = useState(0);
  const [convHasMore, setConvHasMore] = useState(false);
  const [isLoadingMoreConvs, setIsLoadingMoreConvs] = useState(false);
  const [realtimeRefreshKey, setRealtimeRefreshKey] = useState(0);

  // Kéo dãn độ rộng sidebar Details (Min: 200px, Max: 600px, Default: 280px)
  const [detailsWidth, setDetailsWidth] = useState<number>(280);
  const [isResizingDetails, setIsResizingDetails] = useState<boolean>(false);

  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoadingMessages, setIsLoadingMessages] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  // Sentinel div ở ĐẦU danh sách để detect khi người dùng scroll lên đầu
  const topSentinelRef = useRef<HTMLDivElement>(null);
  // Ref container scroll để giữ nguyên vị trí scroll khi prepend messages
  const scrollContainerRef = useRef<HTMLDivElement>(null);

  // Active Image Modal ID (cho phép mở xem tất cả ảnh trong toàn bộ lịch sử cuộc trò chuyện)
  const [activeModalImageId, setActiveModalImageId] = useState<string | null>(null);

  // Tin nhắn đang được chọn để Trả lời (Reply / Quote)
  const [replyingToMessage, setReplyingToMessage] = useState<Message | null>(null);

  // ID của tin nhắn đang được Highlight khi người dùng click vào trích dẫn reply
  const [highlightedMessageId, setHighlightedMessageId] = useState<string | null>(null);

  // Tổng hợp tất cả hình ảnh có trong toàn bộ cuộc hội thoại hiện tại
  const allConversationImages = useMemo(() => {
    const s3BaseUrl = process.env.NEXT_PUBLIC_S3_BASE_URL;
    const list: { id: string; url: string; fileName?: string; senderName?: string; sentAt?: string }[] = [];

    messages.forEach((msg) => {
      if (msg.attachments && msg.attachments.length > 0) {
        msg.attachments.forEach((att, idx) => {
          const isImage =
            att.mime_type?.startsWith("image/") ||
            /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || "");

          if (isImage) {
            const fileUrl =
              att.file_url ||
              (att as unknown as Record<string, string>).fileUrl ||
              (att as unknown as Record<string, string>).url ||
              (att.storage_key ? `${s3BaseUrl}/${att.storage_key}` : "");

            if (fileUrl) {
              list.push({
                id: att.id || `${msg.id}-${idx}`,
                url: fileUrl,
                fileName: att.file_name,
                senderName: msg.sender_name || (msg.sender_type === "CUSTOMER" ? "Khách hàng" : "Agent"),
                sentAt: formatTimestamp(msg.sent_at),
              });
            }
          }
        });
      }
    });

    return list;
  }, [messages]);

  const tenantId = user?.lastActiveTenantId || (typeof window !== "undefined" ? localStorage.getItem("activeWorkspaceId") || "" : "");

  useEffect(() => {
    let isMounted = true;
    setIsLoadingConversations(true);

    const isUnassigned = inboxCategory === "Unassigned" || inboxCategory.toLowerCase().includes("unassigned");
    const isResolved = inboxCategory === "Resolved" || inboxCategory.toLowerCase().includes("resolved");
    const isSpam = inboxCategory === "Spam" || inboxCategory.toLowerCase().includes("spam");
    const isAll = inboxCategory === "All" || inboxCategory.toLowerCase() === "all";
    const isTeamInbox = inboxCategory.startsWith("inbox:");

    let fetchPromise;

    if (isTeamInbox) {
      const inboxId = inboxCategory.replace("inbox:", "");
      fetchPromise = conversationService.getConversationsByInboxPaged(inboxId, tenantId, 0, 15);
    } else if (isUnassigned && tenantId) {
      fetchPromise = conversationService.getUnassignedConversationsPaged(tenantId, currentAgentId, 0, 15);
    } else if (isResolved && tenantId) {
      fetchPromise = conversationService.getResolvedConversationsPaged(tenantId, 0, 15);
    } else if (isSpam && tenantId) {
      fetchPromise = conversationService.getSpamConversationsPaged(tenantId, 0, 15);
    } else if (isAll && tenantId) {
      fetchPromise = conversationService.getActiveConversationsPaged(tenantId, 0, 15);
    } else {
      fetchPromise = conversationService.getConversationsPaged(currentAgentId, 0, 15);
    }

    fetchPromise
      .then((res) => {
        if (!isMounted) return;
        setRealConversations(res.conversations || []);
        setConvHasMore(res.hasMore);
        setConvPage(0);

        if (res.conversations && res.conversations.length > 0) {
          setSelectedConvId((prevId) => {
            if (prevId && res.conversations.some((c) => c.id === prevId)) {
              return prevId;
            }
            const first = res.conversations[0];
            setSelectedCard(toCardChannel(first.channelType));
            return first.id;
          });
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
  }, [currentAgentId, tenantId, inboxCategory]);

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

  // Load 20 tin nhắn mới nhất khi chọn cuộc hội thoại mới (Trang đầu)
  useEffect(() => {
    let isMounted = true;
    setIsLoadingMessages(true);
    setMessages([]);
    setHasMore(false);

    const conversationId = selectedConvId || `conv-${selectedCard}`;
    messageService
      .getMessagesByConversation(conversationId, 20)
      .then((result) => {
        if (isMounted) {
          setMessages(result.messages);
          setHasMore(result.hasMore);
          setIsLoadingMessages(false);
        }
      })
      .catch(() => {
        if (isMounted) setIsLoadingMessages(false);
      });

    return () => {
      isMounted = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedCard, selectedConvId]);

  // Scroll xuống cuối khi lần đầu tải tin nhắn hoặc khi có tin nhắn mới xuất hiện
  useEffect(() => {
    if (!isLoadingMessages && messages.length > 0) {
      messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
    }
  }, [messages.length, isLoadingMessages]);

  // Hàm load thêm tin nhắn CŨ HƠN bằng Cursor (before_id = ID tin nhắn đầu tiên hiện tại)
  const loadMoreMessages = useCallback(async () => {
    if (isLoadingMore || !hasMore || messages.length === 0) return;
    const conversationId = selectedConvId || `conv-${selectedCard}`;
    // ID của tin nhắn CŨ NHẤT hiện đang hiển thị ở đỉnh danh sách
    const oldestMessageId = messages[0]?.id;
    if (!oldestMessageId) return;

    setIsLoadingMore(true);
    try {
      const result = await messageService.getMessagesByConversation(conversationId, 20, oldestMessageId);
      if (result.messages.length > 0) {
        // Giữ nguyên vị trí scroll: lưu scrollHeight trước khi prepend
        const container = scrollContainerRef.current;
        const prevScrollHeight = container?.scrollHeight ?? 0;

        setMessages((prev) => [...result.messages, ...prev]);
        setHasMore(result.hasMore);

        // Sau khi React re-render, khôi phục vị trí scroll
        requestAnimationFrame(() => {
          if (container) {
            container.scrollTop = container.scrollHeight - prevScrollHeight;
          }
        });
      } else {
        setHasMore(false);
      }
    } catch {
      // Ignore
    } finally {
      setIsLoadingMore(false);
    }
  }, [isLoadingMore, hasMore, messages, selectedConvId, selectedCard]);

  // IntersectionObserver theo dõi sentinel ở đầu danh sách để auto-trigger load more
  useEffect(() => {
    const sentinel = topSentinelRef.current;
    if (!sentinel) return;

    const observer = new IntersectionObserver(
      (entries) => {
        if (entries[0].isIntersecting) {
          loadMoreMessages();
        }
      },
      { threshold: 0.1 }
    );

    observer.observe(sentinel);
    return () => observer.disconnect();
  }, [loadMoreMessages]);

  const handleSendMessage = async (filesToSend?: File[]) => {
    const hasFiles = filesToSend && filesToSend.length > 0;
    if (!replyText.trim() && !hasFiles) return;

    const textToSend = replyText.trim();
    setReplyText("");

    let attachments: Attachment[] = [];

    // Nếu người dùng chọn gửi 1 hoặc nhiều file, upload song song (Concurrent) lên AWS S3 qua Presigned URL
    if (hasFiles && filesToSend) {
      try {
        const uploadPromises = filesToSend.map(async (file, idx) => {
          const uploadRes = await storageService.uploadViaPresignedUrl(file);
          return {
            id: uploadRes.id || `att-${Date.now()}-${idx}`,
            storage_key: uploadRes.id,
            file_name: uploadRes.fileName || file.name,
            file_size_byte: file.size,
            mime_type: file.type || "application/octet-stream",
            file_url: uploadRes.url,
          };
        });

        attachments = await Promise.all(uploadPromises);
      } catch (err) {
        console.error("❌ Lỗi khi upload danh sách file lên S3:", err);
        alert("Gửi file thất bại! Không thể tải một hoặc nhiều file lên S3. Vui lòng kiểm tra lại dịch vụ Storage Service.");
        return;
      }
    }

    const targetConvId = selectedConvId || `conv-${selectedCard}`;

    // Tạo previewContent thông minh cho cả Sidebar và Message Content:
    // Nếu có nhập chữ -> Dùng nội dung chữ
    // Nếu chỉ gửi ảnh -> 📷 [Hình ảnh]
    // Nếu chỉ gửi tệp -> 📎 [Tệp đính kèm]
    const hasUploadedFiles = attachments.length > 0;
    const isOnlyImages =
      hasUploadedFiles &&
      attachments.every(
        (a) =>
          a.mime_type?.startsWith("image/") ||
          /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(a.file_name || "")
      );

    let displayContent = textToSend;
    if (!displayContent && hasUploadedFiles) {
      if (isOnlyImages) {
        displayContent =
          attachments.length === 1
            ? "📷 [Hình ảnh]"
            : `📷 [${attachments.length} hình ảnh]`;
      } else {
        displayContent =
          attachments.length === 1
            ? `📎 [Tệp: ${attachments[0].file_name}]`
            : `📎 [${attachments.length} tệp đính kèm]`;
      }
    }

    // Gửi tin nhắn chứa danh sách tất cả file & URL S3 tới Message Service
    const newMsg = await messageService.sendMessage({
      conversation_id: targetConvId,
      direction: "OUTBOUND",
      sender_type: "AGENT",
      sender_id: user?.id || "agent-current",
      sender_name: user?.name || "Tám Khổng (Agent)",
      message_type: attachments.length > 0 ? "MEDIA" : "TEXT",
      content: displayContent,
      reply: replyingToMessage
        ? {
          original_message_id: replyingToMessage.id,
          sender_id: replyingToMessage.sender_id,
          sender_name:
            replyingToMessage.sender_name ||
            (replyingToMessage.direction === "INBOUND" ? "Khách hàng" : "Agent"),
          message_type: replyingToMessage.message_type,
          content: replyingToMessage.content,
          attachments: replyingToMessage.attachments,
        }
        : undefined,
      attachments: attachments.length > 0 ? attachments : undefined,
      delivery_status: "READ",
    });

    setReplyingToMessage(null);
    setMessages((prev) => {
      if (newMsg?.id && prev.some((m) => m.id === newMsg.id)) {
        return prev;
      }
      return [...prev, newMsg];
    });

    setRealConversations((prevList) => {
      const convIndex = prevList.findIndex((c) => c.id === targetConvId || c.id === selectedConvId);
      const nowIso = newMsg.sent_at || new Date().toISOString();

      if (convIndex !== -1) {
        const targetConv = prevList[convIndex];
        const updatedConv = {
          ...targetConv,
          lastMessageContent: displayContent,
          lastMessageSentAt: nowIso,
          lastMessageSenderType: "AGENT",
        };
        const rest = prevList.filter((_, idx) => idx !== convIndex);
        return [updatedConv, ...rest];
      }

      return [
        {
          id: targetConvId,
          contactName: selectedConversation?.contactName || "Khách hàng",
          channelType: selectedCard,
          lastMessageContent: displayContent,
          lastMessageSentAt: nowIso,
          lastMessageSenderType: "AGENT",
          status: "AGENT_HANDLED",
        },
        ...prevList,
      ];
    });
  };

  const handleSelectCard = (channel: CardChannel, convId: string) => {
    if (selectedConvId === convId) return; // Tránh bấm lại cuộc trò chuyện cũ gây kẹt loading
    setSelectedCard(channel);
    setSelectedConvId(convId);
    setSelectedConversation(null);
    setMessages([]);

    // Tự động reset unreadCount = 0 trong state cục bộ ngay lập tức
    setRealConversations((prev) =>
      prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c))
    );

    // Gửi API đánh dấu đã đọc xuống Backend
    conversationService.markAsRead(convId).catch((err) => {
      console.error("Lỗi đánh dấu đã đọc:", err);
    });
  };

  useWebSocket({
    userId: user?.id || user?.agentId || currentAgentId,
    selectedConvId,
    onEvent: (payload) => {
      console.log("📥 [InboxPage] Realtime Event Received:", payload);
      if (payload.type === "message.created" && payload.data) {
        const incomingData = payload.data;
        const targetId = payload.scopeId || incomingData.conversationId || incomingData.conversation_id;
        const senderType = incomingData.senderType || incomingData.sender_type || "CUSTOMER";
        const rawContent = incomingData.content || incomingData.text || "";
        const attachments = incomingData.attachments || [];
        const hasAttachments = Array.isArray(attachments) && attachments.length > 0;
        const isAgentSender = senderType === "AGENT" || incomingData.senderId === user?.id;

        const displayContent = rawContent || (hasAttachments ? (attachments.some((a: any) => (a.mime_type || a.mimeType || '').startsWith('image/') || /\.(png|jpg|jpeg|gif|webp)$/i.test(a.file_name || a.fileName || a.file_url || a.fileUrl || '')) ? '[Hình ảnh]' : '[Tệp đính kèm]') : '');
        const msgType = incomingData.messageType || incomingData.message_type || (hasAttachments ? "MEDIA" : "TEXT");

        // A. Cập nhật mảng tin nhắn nếu đang chọn đúng cuộc hội thoại
        if (targetId === selectedConvId) {
          setMessages((prev) => {
            const incomingMsgId = incomingData.messageId || incomingData.id;
            // Nếu tin nhắn đã có trong danh sách giao diện thì bỏ qua để tránh trùng lặp
            if (incomingMsgId && prev.some((m) => m.id === incomingMsgId)) {
              return prev;
            }

            return [
              ...prev,
              {
                id: incomingMsgId || `msg-${Date.now()}`,
                conversation_id: targetId,
                content: displayContent,
                sender_type: senderType,
                direction: isAgentSender ? "OUTBOUND" : "INBOUND",
                sender_id: incomingData.senderId || "system",
                delivery_status: "SENT",
                sent_at: payload.timestamp || new Date().toISOString(),
                message_type: msgType,
                attachments: attachments,
                reply: incomingData.reply,
              },
            ];
          });
        }

        // B. Cập nhật lastMessage, unreadCount & ĐẨY CUỘC HỘI THOẠI LÊN ĐẦU DANH SÁCH BÊN TRÁI (INDEX 0)
        setRealConversations((prevList) => {
          const convIndex = prevList.findIndex((c) => c.id === targetId);
          const nowIso = payload.timestamp || new Date().toISOString();
          const isCurrentSelected = targetId === selectedConvId;

          if (convIndex !== -1) {
            const targetConv = prevList[convIndex];
            const updatedConv = {
              ...targetConv,
              lastMessageContent: displayContent,
              lastMessageSentAt: nowIso,
              lastMessageSenderType: incomingData.senderType || "CUSTOMER",
              unreadCount: isCurrentSelected
                ? 0
                : (targetConv.unreadCount || 0) + (incomingData.senderType !== "AGENT" ? 1 : 0),
            };
            const rest = prevList.filter((_, idx) => idx !== convIndex);
            return [updatedConv, ...rest];
          }

          return [
            {
              id: targetId,
              contactName: incomingData.senderName || "Khách hàng mới",
              channelType: incomingData.channelType || "messenger",
              lastMessageContent: displayContent,
              lastMessageSentAt: nowIso,
              lastMessageSenderType: senderType,
              unreadCount: !isAgentSender ? 1 : 0,
              status: "PENDING_AGENT",
            },
            ...prevList,
          ];
        });

        // C. Phát Âm thanh, Toast Popup và Browser Push Notification cho tin nhắn từ Khách hàng
        if (!isAgentSender) {
          playChime();

          const targetConv = realConversations.find(
            (c) => c.id === targetId || (targetId && c.id.toLowerCase() === targetId.toLowerCase())
          );
          const contactName = targetConv?.contactName || incomingData.senderName || "Khách hàng mới";
          const messageSnippet = displayContent || rawContent || "Có tin nhắn mới";

          if (targetId !== selectedConvId || document.hidden) {
            showToast({
              conversationId: targetId,
              contactName,
              content: messageSnippet,
              channelType: incomingData.channelType || targetConv?.channelType,
            });

            sendBrowserNotification(
              `Tin nhắn mới từ ${contactName}`,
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

      // 💥 Xử lý sự kiện Realtime Cập nhật Cuộc hội thoại (Inbox Changed, Assigned Agent, Status Changed) - In-place state update không giật lag UI
      if (payload.type === "conversation.updated" && payload.data) {
        const updatedData = payload.data;
        const targetConvId = payload.scopeId || updatedData.id || updatedData.conversationId;

        if (targetConvId) {
          // 1. Kích hoạt re-fetch số đếm badge ở sidebar (chạy ngầm, không reload danh sách)
          setRealtimeRefreshKey((prev) => prev + 1);

          // 2. Cập nhật mượt tại chỗ (In-place state mutation) mảng realConversations
          setRealConversations((prev) => {
            const isTeamInboxView = inboxCategory.startsWith("inbox:");
            const currentViewInboxId = inboxCategory.replace("inbox:", "");
            const isUnassignedView = inboxCategory === "Unassigned" || inboxCategory.toLowerCase().includes("unassigned");
            const isAssignedToMeView = inboxCategory === "Your inbox" || inboxCategory === "Assigned to me";

            const convIndex = prev.findIndex((c) => c.id === targetConvId);

            // Trường hợp 1: Cuộc hội thoại ĐÃ CÓ trong danh sách hiện tại
            if (convIndex !== -1) {
              const existing = prev[convIndex];
              const newInboxId = updatedData.inboxId !== undefined ? updatedData.inboxId : existing.inboxId;
              const newInboxName = updatedData.inboxName !== undefined ? updatedData.inboxName : existing.inboxName;
              const newAssignedAgentId = updatedData.assignedAgentId !== undefined ? updatedData.assignedAgentId : existing.assignedAgentId;
              const newStatus = updatedData.status !== undefined ? updatedData.status : existing.status;

              // Nếu cuộc hội thoại vừa bị chuyển sang Team Inbox khác -> lọc bỏ mượt khỏi danh sách này
              if (isTeamInboxView && newInboxId && newInboxId !== currentViewInboxId) {
                return prev.filter((c) => c.id !== targetConvId);
              }
              // Nếu thuộc Unassigned view nhưng đã được gán agent -> lọc bỏ mượt
              if (isUnassignedView && newAssignedAgentId) {
                return prev.filter((c) => c.id !== targetConvId);
              }
              // Nếu thuộc Assigned to me view nhưng đã gán cho agent khác -> lọc bỏ mượt
              if (isAssignedToMeView && newAssignedAgentId && newAssignedAgentId !== currentAgentId) {
                return prev.filter((c) => c.id !== targetConvId);
              }

              // Cập nhật thuộc tính tại chỗ không reload UI
              return prev.map((c) =>
                c.id === targetConvId
                  ? {
                    ...c,
                    inboxId: newInboxId,
                    inboxName: newInboxName,
                    assignedAgentId: newAssignedAgentId,
                    status: newStatus,
                  }
                  : c
              );
            }

            // Trường hợp 2: Cuộc hội thoại CHƯA CÓ trong danh sách nhưng VỪA ĐƯỢC CHUYỂN VÀO view này từ người khác
            const matchesTeamInbox = isTeamInboxView && updatedData.inboxId === currentViewInboxId;
            const matchesAssignedToMe = isAssignedToMeView && updatedData.assignedAgentId === currentAgentId;
            const matchesUnassigned = isUnassignedView && (!updatedData.assignedAgentId || updatedData.assignedAgentId === "");

            if (matchesTeamInbox || matchesAssignedToMe || matchesUnassigned) {
              // Tải nhẹ 1 chi tiết cuộc hội thoại này từ API và chèn lên đầu danh sách (không bật loading skeleton)
              conversationService.getConversationById(targetConvId).then((item) => {
                if (item) {
                  setRealConversations((currentList) => {
                    if (currentList.some((c) => c.id === item.id)) return currentList;
                    return [item, ...currentList];
                  });
                }
              });
            }

            return prev;
          });

          // 3. Nếu cuộc hội thoại đang mở ở khung chat chính -> cập nhật tại chỗ
          if (targetConvId === selectedConvId) {
            setSelectedConversation((prev) => {
              if (!prev) return prev;
              return {
                ...prev,
                inboxId: updatedData.inboxId !== undefined ? updatedData.inboxId : prev.inboxId,
                inboxName: updatedData.inboxName !== undefined ? updatedData.inboxName : prev.inboxName,
                assignedAgentId: updatedData.assignedAgentId !== undefined ? updatedData.assignedAgentId : prev.assignedAgentId,
                status: updatedData.status !== undefined ? updatedData.status : prev.status,
              };
            });
          }
        }
      }

      // 💥 Xử lý sự kiện Realtime Thả Cảm xúc (Message Reaction Updated)
      if (payload.type === "message.reaction_updated" && payload.data) {
        const { messageId, reactions } = payload.data;
        setMessages((prev) =>
          prev.map((msg) =>
            msg.id === messageId ? { ...msg, reactions: reactions || [] } : msg
          )
        );
      }
    },
  });

  const handleToggleReaction = async (messageId: string, emoji: string) => {
    const userId = user?.id || currentAgentId;
    const userName =
      user?.name ||
      (user?.firstName || user?.lastName
        ? `${user?.lastName || ""} ${user?.firstName || ""}`.trim()
        : "") ||
      (user?.email ? user.email.split("@")[0] : "") ||
      "Agent";

    const userAvatar = user?.avatarUrl || (user as unknown as Record<string, string>)?.avatar || "";

    // Optimistic UI Update (Cập nhật tức thì giao diện trước khi API phản hồi)
    setMessages((prev) =>
      prev.map((msg) => {
        if (msg.id !== messageId) return msg;
        const currentReactions = msg.reactions || [];
        const hasReacted = currentReactions.some(
          (r) => r.user_id === userId && r.emoji === emoji
        );
        const updatedReactions = hasReacted
          ? currentReactions.filter(
            (r) => !(r.user_id === userId && r.emoji === emoji)
          )
          : [
            ...currentReactions,
            {
              emoji,
              user_id: userId,
              user_name: userName,
              user_avatar: userAvatar,
              created_at: new Date().toISOString(),
            },
          ];
        return { ...msg, reactions: updatedReactions };
      })
    );

    try {
      const updatedReactions = await messageService.toggleReaction(
        messageId,
        emoji,
        userId,
        userName,
        userAvatar
      );
      setMessages((prev) =>
        prev.map((msg) =>
          msg.id === messageId ? { ...msg, reactions: updatedReactions } : msg
        )
      );
    } catch (err) {
      console.error("Lỗi khi thả cảm xúc:", err);
    }
  };

  // Hàm di chuyển (Scroll) & Highlight tới tin nhắn gốc khi nhấp vào tin nhắn trích dẫn (Reply)
  const handleJumpToQuotedMessage = async (targetMessageId: string) => {
    if (!targetMessageId) return;

    let currentMessagesList = [...messages];
    let targetFound = currentMessagesList.some((m) => m.id === targetMessageId);
    let currentHasMore = hasMore;

    const conversationId = selectedConvId || `conv-${selectedCard}`;

    // Nếu tin nhắn gốc chưa có trong danh sách hiển thị hiện tại -> Tải thêm trong vòng lặp cho đến khi tìm thấy
    if (!targetFound && currentHasMore) {
      setIsLoadingMore(true);
      let keepLoading = true;

      while (keepLoading && currentHasMore) {
        const oldestId = currentMessagesList[0]?.id;
        if (!oldestId) break;

        try {
          const result = await messageService.getMessagesByConversation(
            conversationId,
            20,
            oldestId
          );

          if (result.messages.length > 0) {
            currentMessagesList = [...result.messages, ...currentMessagesList];
            currentHasMore = result.hasMore;

            if (result.messages.some((m) => m.id === targetMessageId)) {
              targetFound = true;
              keepLoading = false;
            }
          } else {
            currentHasMore = false;
            keepLoading = false;
          }
        } catch {
          keepLoading = false;
        }
      }

      setMessages(currentMessagesList);
      setHasMore(currentHasMore);
      setIsLoadingMore(false);
    }

    // Cuộn mượt mà đến tin nhắn mục tiêu và kích hoạt hiệu ứng Highlight
    requestAnimationFrame(() => {
      setTimeout(() => {
        const el = document.getElementById(`msg-${targetMessageId}`);
        if (el) {
          el.scrollIntoView({ behavior: "smooth", block: "center" });
          setHighlightedMessageId(targetMessageId);

          // Tự động gỡ hiệu ứng highlight sau 2.5s
          setTimeout(() => {
            setHighlightedMessageId(null);
          }, 2500);
        }
      }, 150);
    });
  };

  const handleMarkAsRead = (convId: string) => {
    setRealConversations((prev) =>
      prev.map((c) => (c.id === convId ? { ...c, unreadCount: 0 } : c))
    );

    conversationService.markAsRead(convId).catch((err) => {
      console.error("Lỗi đánh dấu đã đọc:", err);
    });
  };

  const handleMarkAsUnread = (convId: string) => {
    setRealConversations((prev) =>
      prev.map((c) => (c.id === convId ? { ...c, unreadCount: 1 } : c))
    );

    conversationService.markAsUnread(convId).catch((err) => {
      console.error("Lỗi đánh dấu chưa đọc:", err);
    });
  };

  const handleLoadMoreConversations = useCallback(async () => {
    if (isLoadingMoreConvs || !convHasMore) return;
    setIsLoadingMoreConvs(true);
    const nextPage = convPage + 1;
    try {
      let res: ConversationPageResult;

      if (inboxCategory.startsWith("inbox:")) {
        const inboxId = inboxCategory.replace("inbox:", "");
        res = await conversationService.getConversationsByInboxPaged(inboxId, tenantId, nextPage, 15);
      } else if ((inboxCategory === "Unassigned" || inboxCategory.toLowerCase().includes("unassigned")) && tenantId) {
        res = await conversationService.getUnassignedConversationsPaged(tenantId, currentAgentId, nextPage, 15);
      } else if ((inboxCategory === "Resolved" || inboxCategory.toLowerCase().includes("resolved")) && tenantId) {
        res = await conversationService.getResolvedConversationsPaged(tenantId, nextPage, 15);
      } else if ((inboxCategory === "Spam" || inboxCategory.toLowerCase().includes("spam")) && tenantId) {
        res = await conversationService.getSpamConversationsPaged(tenantId, nextPage, 15);
      } else if ((inboxCategory === "All" || inboxCategory.toLowerCase() === "all") && tenantId) {
        res = await conversationService.getActiveConversationsPaged(tenantId, nextPage, 15);
      } else {
        res = await conversationService.getConversationsPaged(currentAgentId, nextPage, 15);
      }

      setRealConversations((prev) => {
        const existingIds = new Set(prev.map((c) => c.id));
        const newConvs = res.conversations.filter((c: ConversationListItem) => !existingIds.has(c.id));
        return [...prev, ...newConvs];
      });
      setConvHasMore(res.hasMore);
      setConvPage(nextPage);
    } catch {
      // Ignore
    } finally {
      setIsLoadingMoreConvs(false);
    }
  }, [isLoadingMoreConvs, convHasMore, convPage, currentAgentId, tenantId, inboxCategory]);

  const handleAssignAgent = async (targetAgentId: string | null) => {
    if (!selectedConvId) return;
    const updated = await conversationService.assignAgent(selectedConvId, targetAgentId);
    if (updated) {
      setRealConversations((prev) =>
        prev.map((c) => (c.id === selectedConvId ? { ...c, assignedAgentId: targetAgentId || undefined } : c))
      );
      setRealtimeRefreshKey((prev) => prev + 1);
    }
  };

  const handleChangeTeamInbox = async (targetInboxId: string) => {
    if (!selectedConvId) return;
    const updated = await conversationService.changeConversationInbox(selectedConvId, targetInboxId);
    if (updated) {
      setRealConversations((prev) => {
        const isTeamInboxView = inboxCategory.startsWith("inbox:");
        const currentViewInboxId = inboxCategory.replace("inbox:", "");
        if (isTeamInboxView && currentViewInboxId !== targetInboxId) {
          return prev.filter((c) => c.id !== selectedConvId);
        }
        return prev.map((c) => (c.id === selectedConvId ? { ...c, inboxId: targetInboxId, inboxName: updated.inboxName } : c));
      });
      setSelectedConversation(updated);
      setRealtimeRefreshKey((prev) => prev + 1);
    }
  };

  // Sự kiện Kéo dãn độ rộng Sidebar Details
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

  // Lấy thông tin cuộc hội thoại đang chọn (từ danh sách realConversations hoặc từ API detail)
  const activeConversation = useMemo(() => {
    const found = realConversations.find((c) => c.id === selectedConvId);
    if (found) return found;
    return selectedConversation;
  }, [realConversations, selectedConvId, selectedConversation]);

  return (
    <div className="flex flex-col h-full w-full overflow-hidden bg-[#090a0d] text-white">
      {permission !== "granted" && (
        <div className="flex items-center justify-between px-4 py-2 bg-sky-500/10 border-b border-sky-500/20 text-xs text-sky-300 shrink-0">
          <div className="flex items-center gap-2">
            <span>🔔</span>
            <span>Bật thông báo Trình duyệt để nhận Thông báo Desktop ở góc dưới màn hình Windows khi có tin nhắn mới từ khách hàng.</span>
          </div>
          <button
            onClick={requestPermission}
            className="px-3 py-1 bg-indigo-600 hover:bg-indigo-500 text-white font-bold rounded-lg transition text-[11px]"
          >
            Bật thông báo ngay
          </button>
        </div>
      )}

      <div
        className={`grid h-full min-h-0 w-full flex-1 divide-x divide-white/5 overflow-hidden ${isResizingDetails ? "select-none cursor-col-resize" : ""
          }`}
        style={{ gridTemplateColumns: `240px 250px 1fr ${detailsWidth}px` }}
      >
        <InboxSidebar inboxCategory={inboxCategory} onSelectCategory={setInboxCategory} user={user || undefined} realtimeRefreshKey={realtimeRefreshKey} />

        <ConversationList
          user={user}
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
        />

        <ChatStream
          selectedCard={selectedCard}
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
          onOpenImageModal={(imageId) => setActiveModalImageId(imageId)}
          onToggleReaction={handleToggleReaction}
          onReplyMessage={(msg) => setReplyingToMessage(msg)}
          onSelectQuotedMessage={handleJumpToQuotedMessage}
          highlightedMessageId={highlightedMessageId}
          replyingToMessage={replyingToMessage}
          onCancelReply={() => setReplyingToMessage(null)}
          currentUserId={user?.id || currentAgentId}
        />

        <InboxDetailsSidebar
          detailsTab={detailsTab}
          onSelectTab={setDetailsTab}
          selectedCard={selectedCard}
          selectedConversation={activeConversation}
          currentUserId={user?.id || currentAgentId}
          tenantId={tenantId}
          onAssignAgent={handleAssignAgent}
          onChangeTeamInbox={handleChangeTeamInbox}
          onMouseDownResize={handleMouseDownDetailsResize}
          style={{ width: `${detailsWidth}px` }}
        />

        {/* Conversation-Wide Image Viewer Modal */}
        <ImageModal
          isOpen={!!activeModalImageId}
          images={allConversationImages}
          currentIndex={Math.max(
            0,
            allConversationImages.findIndex((img) => img.id === activeModalImageId)
          )}
          onClose={() => setActiveModalImageId(null)}
          onSelectIndex={(index) => {
            if (allConversationImages[index]) {
              setActiveModalImageId(allConversationImages[index].id);
            }
          }}
        />
      </div>
    </div>
  );
}

export function InboxPageFeature() {
  return (
    <MessageToastProvider>
      <InboxPageContent />
    </MessageToastProvider>
  );
}
