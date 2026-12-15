import { useState, useEffect, useCallback, useMemo, useRef } from "react";
import { messageService, Message, Attachment, isPrivateChatAttachment, resolveMessageTimestamp } from "@/services/message.service";
import { storageService } from "@/services/storage.service";
import { chatUploadMime, chatUploadProblem, isChatImageMime } from "@/services/chat-upload-policy";
import { CardChannel } from "../types/inbox.types";
import { ConversationDetailItem, ConversationListItem, conversationService } from "@/services/conversation.service";
import { toast } from "@/components/ui/toast";
import { buildEmailReplyTarget, EmailReplyTarget } from "../utils/email-reply-target";

interface UseInboxMessagesOptions {
  tenantId: string;
  formatTimestamp: (value?: string) => string;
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
  tenantId,
  formatTimestamp,
  selectedConvId,
  selectedConversation,
  user,
  currentAgentId,
  setRealConversations,
  setSelectedConversation,
  setSelectedConvId,
}: UseInboxMessagesOptions) {
  const sendScope = JSON.stringify([tenantId, user?.id, selectedConvId]);
  const currentSendScope = useRef(sendScope);
  useEffect(() => {
    currentSendScope.current = sendScope;
    return () => { currentSendScope.current = ""; };
  }, [sendScope]);
  const [replyDraft, setReplyDraft] = useState<{ scope: string; text: string } | null>(null);
  const replyText = replyDraft?.scope === sendScope ? replyDraft.text : "";
  const setReplyText = useCallback((value: React.SetStateAction<string>) => {
    if (currentSendScope.current !== sendScope) return;
    setReplyDraft((draft) => ({
      scope: sendScope,
      text: typeof value === "function" ? value(draft?.scope === sendScope ? draft.text : "") : value,
    }));
  }, [sendScope]);
  const [messages, setMessages] = useState<Message[]>([]);
  const [imageDraft, setImageDraft] = useState<{
    scope: string; message: Message; serverId?: string; keys?: string[];
  } | null>(null);
  useEffect(() => {
    setImageDraft((draft) => draft?.scope === sendScope ? draft : null);
  }, [sendScope]);
  const visibleMessages = useMemo(() => {
    if (!imageDraft || imageDraft.scope !== sendScope) return messages;
    const keys = imageDraft.keys;
    // WebSocket may report the message before the POST returns. Match exact server-issued object keys.
    const serverId = imageDraft.serverId || (keys?.length ? messages.find((message) =>
      message.conversation_id === imageDraft.message.conversation_id &&
      message.direction === imageDraft.message.direction && message.attachments?.length === keys.length &&
      keys.every((key, index) => message.attachments?.[index]?.storage_key === key),
    )?.id : undefined);
    if (!serverId) return [...messages, imageDraft.message];
    const preview = imageDraft.message.localImageSend;
    return messages.map((message) => message.id === serverId && preview
      ? { ...message, localImageSend: { ...preview, phase: "saved" as const },
        delivery_status: !imageDraft.serverId && message.delivery_status === "SENT"
          ? "PENDING" as const : message.delivery_status }
      : message);
  }, [messages, imageDraft, sendScope]);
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
  const [emailReplyTarget, setEmailReplyTarget] = useState<EmailReplyTarget | null>(null);
  // Load 20 newest messages when selecting a new conversation

  const reloadLatestMessages = useCallback(async (conversationId: string) => {
    if (!conversationId) return;
    const result = await messageService.getMessagesByConversation(conversationId, 20);
    setMessages(result.messages);
    setHasMore(result.hasMore);
  }, []);

  const handleReplyEmailMessage = useCallback((message: Message) => {
    const target = buildEmailReplyTarget(message);

    if (!target) {
      toast.error("This email cannot be replied to because it is missing email headers.");
      return;
    }

    setEmailReplyTarget(target);
  }, []);

  useEffect(() => {
    setEmailReplyTarget(null);
  }, [selectedConversation?.id]);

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
    reloadLatestMessages(conversationId)
      .then((result) => {
        if (isMounted) setIsLoadingMessages(false);
      })
      .catch(() => {
        if (isMounted) setIsLoadingMessages(false);
      });

    return () => {
      isMounted = false;
    };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedConvId, reloadLatestMessages]);

  const handleEmailSent = useCallback(() => {
    const conversationId = selectedConvId;
    if (!conversationId) return;

    [0, 800, 2000, 4000].forEach((delayMs) => {
      window.setTimeout(() => {
        reloadLatestMessages(conversationId).catch(() => {
          // Outbound message save is asynchronous; ignore transient refresh failures.
        });
      }, delayMs);
    });
  }, [selectedConvId, reloadLatestMessages]);

  // Scroll to bottom on initial message load or when new message arrives
  useEffect(() => {
    if (!isLoadingMessages && messages.length > 0) {
      messagesEndRef.current?.scrollIntoView({ behavior: "smooth" });
    }
  }, [visibleMessages.length, isLoadingMessages]);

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
          if (isPrivateChatAttachment(att)) return;
          const attachmentKind = (att.attachment_kind || att.facebook_type || "").toLowerCase();
          const isSticker =
            attachmentKind === "sticker" ||
            att.file_name?.toLowerCase().includes("sticker") ||
            Boolean(att.facebook_payload?.sticker_id);
          const isImage =
            !isSticker &&
            (att.mime_type?.startsWith("image/") ||
              /\.(png|jpg|jpeg|gif|webp|svg)$/i.test(att.file_name || ""));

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
                fileName: /^facebook-(file|image|sticker|video|audio)-\d+/i.test(att.file_name || "")
                  ? undefined
                  : att.file_name,
                senderName: msg.sender_name || (msg.sender_type === "CUSTOMER" ? "Customer" : "Agent"),
                sentAt: formatTimestamp(resolveMessageTimestamp(msg.sent_at, msg.created_at)),
              });
            }
          }
        });
      }
    });

    return list;
  }, [messages, formatTimestamp]);

  /** Trả true khi gửi thành công, false nếu dừng giữa chừng (lỗi upload, lỗi tự assign...). */
  const handleSendMessage = useCallback(async (filesToSend?: File[], options?: SendMessageOptions): Promise<boolean> => {
    const hasFiles = filesToSend && filesToSend.length > 0;
    if (!replyText.trim() && !hasFiles) return false;
    if (!selectedConvId) return false;

    const textToSend = replyText.trim();
    const channelType = selectedConversation?.channelType?.toUpperCase();
    // Every chat channel and every internal note uploads through server-issued grants (plan D3). Email
    // replies have their own composer and attachment flow.
    const privateUpload = Boolean(hasFiles &&
      process.env.NEXT_PUBLIC_CHAT_PRIVATE_ATTACHMENTS_ENABLED === "true" &&
      selectedConversation?.id === selectedConvId &&
      (options?.isInternal || channelType !== "EMAIL"));
    const uploadProblem = filesToSend?.length
      ? chatUploadProblem(filesToSend, options?.isInternal ? undefined : channelType)
      : null;
    if (uploadProblem) {
      toast.error(uploadProblem);
      return false;
    }
    const draftId = privateUpload ? `local-image-${crypto.randomUUID()}` : undefined;
    const updateImageDraft = (
      phase: NonNullable<Message["localImageSend"]>["phase"], serverId?: string, keys?: string[],
    ) => {
      if (!draftId || currentSendScope.current !== sendScope) return;
      setImageDraft((draft) => {
        if (draft?.message.id !== draftId || !draft.message.localImageSend) return draft;
        return { ...draft, serverId, keys: keys ?? draft.keys, message: {
          ...draft.message, localImageSend: { ...draft.message.localImageSend, phase },
        } };
      });
    };
    if (draftId && filesToSend) {
      setImageDraft({ scope: sendScope, message: {
        id: draftId,
        conversation_id: selectedConvId,
        direction: options?.isInternal ? "INTERNAL" : "OUTBOUND",
        is_internal: options?.isInternal ?? false,
        sender_type: "AGENT",
        sender_id: currentAgentId || user?.id || "agent-current",
        sender_name: user?.name || "Agent",
        message_type: "MEDIA",
        content: textToSend,
        delivery_status: "PENDING",
        sent_at: new Date().toISOString(),
        localImageSend: { id: draftId, files: filesToSend, phase: "uploading" },
      } });
    }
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
        updateImageDraft("upload_failed");
        if (privateUpload && currentSendScope.current !== sendScope) return false;
        const errMsg = err?.data?.message || err?.message || "This conversation has already been taken by another teammate.";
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
          console.error("Failed to sync conversation status:", syncErr);
        }

        return false;
      }



    }

    let attachments: Attachment[] = [];
    let uploadGrants: { key: string; token: string }[] = [];

    if (hasFiles && filesToSend) {
      try {
        if (privateUpload) {
          if (currentSendScope.current !== sendScope) return false;
          uploadGrants = await Promise.all(filesToSend.map(
            (file) => storageService.uploadPrivateChatFile(selectedConvId, file),
          ));
          if (currentSendScope.current !== sendScope) return false;
        } else {
          attachments = await Promise.all(filesToSend.map(async (file, idx) => {
            const uploadRes = await storageService.uploadViaPresignedUrl(file);
            return {
              id: uploadRes.id || `att-${Date.now()}-${idx}`,
              storage_key: uploadRes.id,
              file_name: uploadRes.fileName || file.name,
              file_size_byte: file.size,
              mime_type: file.type || "application/octet-stream",
              file_url: uploadRes.url,
            };
          }));
        }
      } catch {
        if (privateUpload && currentSendScope.current !== sendScope) return false;
        updateImageDraft("upload_failed");
        toast.error("File upload failed. Please try again.");
        setReplyText((draft) => draft || textToSend);
        return false;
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

    const privateImagesOnly = Boolean(filesToSend?.every((file) => {
      const mime = chatUploadMime(file);
      return mime ? isChatImageMime(mime) : false;
    }));
    let displayContent = textToSend || (!privateUpload || !filesToSend ? "" : privateImagesOnly
      ? (uploadGrants.length === 1 ? "[Image]" : `[${uploadGrants.length} images]`)
      : (uploadGrants.length === 1 ? `[File: ${filesToSend[0].name}]` : `[${uploadGrants.length} attachments]`));
    if (!displayContent && hasUploadedFiles) {
      if (isOnlyImages) {
        displayContent =
          attachments.length === 1
            ? "[Image]"
            : `[${attachments.length} images]`;
      } else {
        displayContent =
          attachments.length === 1
            ? `[File: ${attachments[0].file_name}]`
            : `[${attachments.length} attachments]`;
      }
    }

    const send = () => privateUpload ? messageService.sendPrivateAttachments({
      conversationId: targetConvId,
      senderId: currentAgentId || user?.id || "agent-current",
      senderName: user?.name || "Agent",
      content: displayContent,
      uploadTokens: uploadGrants.map(({ token }) => token),
      replyTo: replyingToMessage?.conversation_id === targetConvId ? replyingToMessage.id : undefined,
      isInternal: options?.isInternal ?? false,
      mentionedAgentIds: options?.mentionedAgentIds ?? [],
    }) : messageService.sendMessage({
      conversation_id: targetConvId,
      direction: options?.isInternal ? "INTERNAL" : "OUTBOUND",
      sender_type: "AGENT",
      sender_id: currentAgentId || user?.id || "agent-current",
      sender_name: user?.name || "Agent",
      message_type: attachments.length > 0 ? "MEDIA" : "TEXT",
      content: displayContent,
      reply: replyingToMessage
        ? {
          original_message_id: replyingToMessage.id,
          sender_id: replyingToMessage.sender_id,
          sender_name:
            replyingToMessage.sender_name ||
            (replyingToMessage.direction === "INBOUND" ? "Customer" : "Agent"),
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

    let newMsg: Message;
    updateImageDraft("saving", undefined, uploadGrants.map(({ key }) => key));
    try {
      newMsg = await send();
    } catch {
      updateImageDraft("unconfirmed");
      if (!privateUpload || currentSendScope.current === sendScope) {
        setReplyText((draft) => draft || textToSend);
        toast.error("Message was not confirmed. Check the conversation before trying again.");
      }
      return false;
    }
    if (privateUpload && currentSendScope.current !== sendScope) return true;

    updateImageDraft("saved", newMsg.id);
    setReplyingToMessage(null);
    setMessages((prev) => {
      if (prev.some((m) => m.id === newMsg.id)) {
        return privateUpload ? prev.map((message) => message.id === newMsg.id ? {
          ...message, ...newMsg, delivery_status: message.delivery_status === "SENT"
            ? newMsg.delivery_status : message.delivery_status,
        } : message) : prev;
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
          contactName: selectedConversation?.contactName || "Customer",
          channelType: selectedConversation?.channelType || "messenger",
          lastMessageContent: displayContent,
          lastMessageSentAt: nowIso,
          lastMessageSenderType: "AGENT",
          status: "AGENT_HANDLED",
        },
        ...prevList,
      ];
    });
    return true;
  }, [replyText, selectedConvId, user, replyingToMessage, selectedConversation, setRealConversations,
    currentAgentId, sendScope, setReplyText, setSelectedConvId, setSelectedConversation]);

  const handleToggleReaction = useCallback(async (messageId: string, emoji: string) => {
    const userId = user?.id || currentAgentId || user?.email || "agent-current";
    const userName =
      user?.name ||
      (user?.firstName || user?.lastName
        ? `${user?.lastName || ""} ${user?.firstName || ""}`.trim()
        : "") ||
      (user?.email ? user.email.split("@")[0] : "") ||
      "Agent";

    const userAvatar = user?.avatarUrl || (user as unknown as Record<string, string>)?.avatar || "";
    const currentMessage = messages.find((msg) => msg.id === messageId);
    const reactionAction: "react" | "unreact" = currentMessage?.reactions?.some(
      (r) => r.user_id === userId && r.emoji === emoji
    )
      ? "unreact"
      : "react";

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
            ...currentReactions.filter((r) => r.user_id !== userId),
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
        userAvatar,
        reactionAction
      );
      if (updatedReactions) {
        setMessages((prev) =>
          prev.map((msg) =>
            msg.id === messageId ? { ...msg, reactions: updatedReactions } : msg
          )
        );
      }
    } catch (err) {
      console.error("Error adding reaction:", err);
    }
  }, [user, currentAgentId, messages]);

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
    messages: visibleMessages,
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
    emailReplyTarget,
    onReplyEmailMessage: handleReplyEmailMessage,
    onCancelEmailReply: () => setEmailReplyTarget(null),
    onEmailSent: handleEmailSent,
  };
}
