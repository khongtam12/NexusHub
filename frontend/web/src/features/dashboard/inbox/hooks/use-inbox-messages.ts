import { useState, useEffect, useCallback, useMemo, useRef } from "react";
import { messageService, Message, Attachment } from "@/services/message.service";
import { storageService } from "@/services/storage.service";
import { CardChannel } from "../types/inbox.types";
import { formatTimestamp } from "../utils/inbox-helpers";
import { ConversationDetailItem, ConversationListItem, conversationService } from "@/services/conversation.service";
import { toast } from "@/components/ui/toast";

interface UseInboxMessagesOptions {
  selectedConvId: string;
  selectedConversation: ConversationDetailItem | null;
  user: { id?: string; name?: string; firstName?: string; lastName?: string; email?: string; avatarUrl?: string } | null;
  currentAgentId: string;
  setRealConversations: React.Dispatch<React.SetStateAction<ConversationListItem[]>>;
  setSelectedConversation: React.Dispatch<React.SetStateAction<ConversationDetailItem | null>>;
  setSelectedConvId: React.Dispatch<React.SetStateAction<string>>;
}

interface SendMessageOptions {
  isInternal?: boolean;
  mentionedAgentIds?: string[];
}

export function useInboxMessages({
  selectedConvId,
  selectedConversation,
  user,
  currentAgentId,
  setRealConversations,
  setSelectedConversation,
  setSelectedConvId,
}: UseInboxMessagesOptions) {
  const [replyText, setReplyText] = useState("");
  const [messages, setMessages] = useState<Message[]>([]);
  const [isLoadingMessages, setIsLoadingMessages] = useState(true);
  const [isLoadingMore, setIsLoadingMore] = useState(false);
  const [hasMore, setHasMore] = useState(false);
  const [replyingToMessage, setReplyingToMessage] = useState<Message | null>(null);
  const [highlightedMessageId, setHighlightedMessageId] = useState<string | null>(null);

  const messagesEndRef = useRef<HTMLDivElement>(null);
  const topSentinelRef = useRef<HTMLDivElement>(null);
  const scrollContainerRef = useRef<HTMLDivElement>(null);
  const [composerMode, setComposerMode] = useState<"reply" | "internal_note">("reply");
  const [mentionedAgentIds, setMentionedAgentIds] = useState<string[]>([]);

  // Load 20 newest messages when selecting a new conversation
  useEffect(() => {
    let isMounted = true;

    if (!selectedConvId) {
      setIsLoadingMessages(false);
      setMessages([]);
      setHasMore(false);
      setReplyingToMessage(null);
      setHighlightedMessageId(null);
      return () => {
        isMounted = false;
      };
    }

    setIsLoadingMessages(true);
    setMessages([]);
    setHasMore(false);

    const conversationId = selectedConvId;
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
  }, [selectedConvId]);

  // Scroll to bottom on initial message load or when new message arrives
  useEffect(() => {
    if (!isLoadingMessages && messages.length > 0) {
      messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
    }
  }, [messages.length, isLoadingMessages]);

  // Cursor-based pagination to load older messages
  const loadMoreMessages = useCallback(async () => {
    if (isLoadingMore || !hasMore || messages.length === 0) return;
    if (!selectedConvId) return;
    const conversationId = selectedConvId;
    const oldestMessageId = messages[0]?.id;
    if (!oldestMessageId) return;

    setIsLoadingMore(true);
    try {
      const result = await messageService.getMessagesByConversation(conversationId, 20, oldestMessageId);
      if (result.messages.length > 0) {
        const container = scrollContainerRef.current;
        const prevScrollHeight = container?.scrollHeight ?? 0;

        setMessages((prev) => [...result.messages, ...prev]);
        setHasMore(result.hasMore);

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
  }, [isLoadingMore, hasMore, messages, selectedConvId]);

  // IntersectionObserver for top sentinel (auto load more on scroll up)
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

  // All images in current conversation for ImageModal preview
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

  const handleSendMessage = useCallback(async (filesToSend?: File[], options?: SendMessageOptions) => {
    const hasFiles = filesToSend && filesToSend.length > 0;
    if (!replyText.trim() && !hasFiles) return;
    if (!selectedConvId) return;

    const textToSend = replyText.trim();
    setReplyText("");

    if (!selectedConversation?.assignedAgentId && selectedConversation?.selfAssignOnReply) {
      try {
        const updated = await conversationService.assignAgent(
          selectedConvId,
          currentAgentId,
          selectedConversation.version
        );
        if (updated) {
          setSelectedConversation(updated);
          setRealConversations((prev) =>
            prev.map((c) =>
              c.id === selectedConvId
                ? {
                  ...c,
                  assignedAgentId: currentAgentId,
                  version: updated.version,
                }
                : c
            )
          );
        }
      } catch (err: any) {
        const errMsg = err?.data?.message || err?.message || "Cuộc trò chuyện đã được nhận bởi một nhân viên khác.";
        toast.error(errMsg);
        setReplyText(textToSend);

        try {
          const freshConv = await conversationService.getConversationById(selectedConvId);
          if (freshConv) {
            if (freshConv.assignedAgentId && freshConv.assignedAgentId !== currentAgentId) {
              setSelectedConvId("");
              setSelectedConversation(null);

              setRealConversations((prev) => prev.filter((c) => c.id !== selectedConvId));
            } else {
              setSelectedConversation(freshConv);
              setRealConversations((prev) =>
                prev.map((c) =>
                  c.id === selectedConvId
                    ? {
                      ...c,
                      assignedAgentId: freshConv.assignedAgentId,
                      version: freshConv.version,
                    }
                    : c
                )
              );
            }
          }
        } catch (syncErr) {
          console.error("Lỗi khi đồng bộ trạng thái cuộc trò chuyện:", syncErr);
        }

        return;
      }



    }

    let attachments: Attachment[] = [];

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
        console.error("🚨 Lỗi khi upload danh sách file lên S3:", err);
        alert("Gửi file thất bại! Không thể tải một hoặc nhiều file lên S3. Vui lòng kiểm tra lại dịch vụ Storage Service.");
        return;
      }
    }

    const targetConvId = selectedConvId;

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

    const newMsg = await messageService.sendMessage({
      conversation_id: targetConvId,
      direction: options?.isInternal ? "INTERNAL" : "OUTBOUND",
      sender_type: "AGENT",
      sender_id: currentAgentId || user?.id || "agent-current",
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
      is_internal: options?.isInternal ?? false,
      mentioned_agent_ids: options?.mentionedAgentIds ?? [],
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
          channelType: selectedConversation?.channelType || "messenger",
          lastMessageContent: displayContent,
          lastMessageSentAt: nowIso,
          lastMessageSenderType: "AGENT",
          status: "AGENT_HANDLED",
        },
        ...prevList,
      ];
    });
  }, [replyText, selectedConvId, user, replyingToMessage, selectedConversation, setRealConversations]);

  const handleToggleReaction = useCallback(async (messageId: string, emoji: string) => {
    const userId = user?.id || currentAgentId;
    const userName =
      user?.name ||
      (user?.firstName || user?.lastName
        ? `${user?.lastName || ""} ${user?.firstName || ""}`.trim()
        : "") ||
      (user?.email ? user.email.split("@")[0] : "") ||
      "Agent";

    const userAvatar = user?.avatarUrl || (user as unknown as Record<string, string>)?.avatar || "";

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
  }, [user, currentAgentId]);

  const handleJumpToQuotedMessage = useCallback(async (targetMessageId: string) => {
    if (!targetMessageId) return;
    if (!selectedConvId) return;

    let currentMessagesList = [...messages];
    let targetFound = currentMessagesList.some((m) => m.id === targetMessageId);
    let currentHasMore = hasMore;

    const conversationId = selectedConvId;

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

    requestAnimationFrame(() => {
      setTimeout(() => {
        const el = document.getElementById(`msg-${targetMessageId}`);
        if (el) {
          el.scrollIntoView({ behavior: "smooth", block: "center" });
          setHighlightedMessageId(targetMessageId);

          setTimeout(() => {
            setHighlightedMessageId(null);
          }, 2500);
        }
      }, 150);
    });
  }, [messages, hasMore, selectedConvId]);

  return {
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
    allConversationImages,
    messagesEndRef,
    topSentinelRef,
    scrollContainerRef,
    handleSendMessage,
    handleToggleReaction,
    handleJumpToQuotedMessage,
  };
}
