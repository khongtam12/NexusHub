"use client";

import { RefObject, useEffect, useMemo, useRef, useState } from "react";
import dynamic from "next/dynamic";
import { Theme, EmojiStyle, EmojiClickData } from "emoji-picker-react";
import { Message, messageService } from "@/services/message.service";
import { ConversationDetailItem, conversationService } from "@/services/conversation.service";
import { MessageBubble } from "./message-bubble";
import { useMentionAgents } from "../hooks/use-mention-agents";
import { MentionAutocomplete } from "./mention-autocomplete";
import { MentionRange, MentionableAgent } from "../types/mention.types";
import { Button } from "antd";

const EmojiPicker = dynamic(() => import("emoji-picker-react"), {
  ssr: false,
  loading: () => (
    <div className="flex items-center justify-center h-64 w-80 bg-[#1a1f2c] border border-white/10 rounded-2xl text-xs text-slate-400 shadow-2xl">
      <span className="animate-spin mr-2">⏳</span> Đang tải bộ emoji...
    </div>
  ),
});

interface ChatStreamProps {
  selectedCard: string;
  selectedConvId: string;
  selectedConversation: ConversationDetailItem | null;
  messages: Message[];
  isLoadingMessages: boolean;
  isLoadingMore?: boolean;
  hasMore?: boolean;
  replyText: string;
  onChangeReplyText: (text: string) => void;
  onSendMessage: (files?: File[], options?: { isInternal?: boolean; mentionedAgentIds?: string[] }) => void;
  messagesEndRef: RefObject<HTMLDivElement | null>;
  scrollContainerRef?: RefObject<HTMLDivElement | null>;
  topSentinelRef?: RefObject<HTMLDivElement | null>;
  formatTimestamp: (isoString?: string) => string;
  selectedFiles?: File[];
  onSelectFiles?: (files: File[]) => void;
  onOpenImageModal?: (imageId: string) => void;
  onToggleReaction?: (messageId: string, emoji: string) => void;
  onReplyMessage?: (message: Message) => void;
  onSelectQuotedMessage?: (originalMessageId: string) => void;
  highlightedMessageId?: string | null;
  replyingToMessage?: Message | null;
  onCancelReply?: () => void;
  currentUserId?: string;
  tenantId?: string;
  currentUserRole?: string;
  viewers?: string[];
  typers?: string[];
  sendCommand?: (action: string, topic: string) => void;
  presenceEnabled?: boolean;
  aiProcessingStep?: string | null;
}

const QUICK_REPLIES = [
  "Xin chào! Mình có thể giúp gì cho bạn?",
  "Dạ, bạn cho mình xin thêm thông tin được không ạ?",
  "Cảm ơn bạn đã liên hệ! Chúng mình sẽ kiểm tra và phản hồi ngay.",
  "Vấn đề này đã được ghi nhận và đang tiến hành xử lý ạ.",
];

export function ChatStream({
  selectedCard,
  selectedConvId,
  selectedConversation,
  messages,
  isLoadingMessages,
  isLoadingMore = false,
  hasMore = false,
  replyText,
  onChangeReplyText,
  onSendMessage,
  messagesEndRef,
  scrollContainerRef,
  topSentinelRef,
  formatTimestamp,
  selectedFiles: externalSelectedFiles,
  onSelectFiles: externalOnSelectFiles,
  onOpenImageModal,
  onToggleReaction,
  onReplyMessage,
  onSelectQuotedMessage,
  highlightedMessageId,
  replyingToMessage,
  onCancelReply,
  currentUserId,
  tenantId,
  currentUserRole,
  viewers = [],
  typers = [],
  sendCommand,
  presenceEnabled = true,
  aiProcessingStep = null,
}: ChatStreamProps) {
  const [internalFiles, setInternalFiles] = useState<File[]>([]);
  const [showEmojiPicker, setShowEmojiPicker] = useState(false);
  const [showQuickReplies, setShowQuickReplies] = useState(false);
  const [showMentionPicker, setShowMentionPicker] = useState(false);
  const [mentionRange, setMentionRange] = useState<MentionRange | null>(null);
  const [mentionActiveIndex, setMentionActiveIndex] = useState(0);
  const [selectedMentionIds, setSelectedMentionIds] = useState<string[]>([]);
  const textareaRef = useRef<HTMLTextAreaElement | null>(null);

  const isTypingLocal = useRef(false);
  const typingTimeoutRef = useRef<NodeJS.Timeout | null>(null);

  const handleLocalTyping = () => {
    if (!presenceEnabled) return;
    if (!sendCommand || !selectedConvId) return;

    if (!isTypingLocal.current) {
      isTypingLocal.current = true;
      sendCommand("typing:start", `conversation:${selectedConvId}`);
    }

    if (typingTimeoutRef.current) {
      clearTimeout(typingTimeoutRef.current);
    }

    typingTimeoutRef.current = setTimeout(() => {
      isTypingLocal.current = false;
      sendCommand("typing:stop", `conversation:${selectedConvId}`);
    }, 3000);
  };

  const forceStopLocalTyping = () => {
    if (!presenceEnabled) return;
    if (!sendCommand || !selectedConvId || !isTypingLocal.current) return;

    isTypingLocal.current = false;
    if (typingTimeoutRef.current) {
      clearTimeout(typingTimeoutRef.current);
    }
    sendCommand("typing:stop", `conversation:${selectedConvId}`);
  };

  useEffect(() => {
    return () => {
      if (typingTimeoutRef.current) {
        clearTimeout(typingTimeoutRef.current);
      }
    };
  }, [selectedConvId]);

  const fileInputRef = useRef<HTMLInputElement | null>(null);
  const { mentionableAgents } = useMentionAgents({
    tenantId,
    query: mentionRange?.query,
    currentUserRole,
    currentTeamInboxId: selectedConversation?.inboxId,
  });

  const isInternal = useMemo(() => {
    return selectedMentionIds.some((id) => {
      const agent = mentionableAgents.find((a) => a.id === id);
      return agent && replyText.includes(`@${agent.name}`);
    });
  }, [selectedMentionIds, replyText, mentionableAgents]);

  const currentFiles = externalSelectedFiles !== undefined ? externalSelectedFiles : internalFiles;

  const setCurrentFiles = (files: File[] | ((prev: File[]) => File[])) => {
    if (externalOnSelectFiles) {
      const nextFiles = typeof files === "function" ? files(externalSelectedFiles || []) : files;
      externalOnSelectFiles(nextFiles);
    } else {
      setInternalFiles(files);
    }
  };

  useEffect(() => {
    setMentionRange(null);
    setShowMentionPicker(false);
    setMentionActiveIndex(0);
    setSelectedMentionIds([]);
  }, [selectedConvId]);

  const filteredMentionAgents = useMemo(() => {
    if (!showMentionPicker || !mentionRange) return [];
    const query = mentionRange.query.trim().toLowerCase();
    const baseList = mentionableAgents;

    if (!query) {
      return baseList.slice(0, 8);
    }

    return baseList
      .filter((agent) => {
        const haystack = `${agent.name} ${agent.email || ""}`.toLowerCase();
        return haystack.includes(query);
      })
      .slice(0, 8);
  }, [showMentionPicker, mentionRange, mentionableAgents]);

  useEffect(() => {
    if (mentionActiveIndex >= filteredMentionAgents.length) {
      setMentionActiveIndex(0);
    }
  }, [filteredMentionAgents.length, mentionActiveIndex]);

  const handleFileChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      const newFiles = Array.from(e.target.files);
      setCurrentFiles((prev) => [...prev, ...newFiles]);
    }
  };

  const handlePaste = (e: React.ClipboardEvent) => {
    const items = e.clipboardData?.items;
    if (!items) return;

    const pastedFiles: File[] = [];
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (item.type && item.type.startsWith("image/")) {
        const file = item.getAsFile();
        if (file) {
          const ext = item.type.split("/")[1] || "png";
          const renamedFile = new File([file], `screenshot_${Date.now()}.${ext}`, { type: item.type });
          pastedFiles.push(renamedFile);
        }
      }
    }

    if (pastedFiles.length > 0) {
      e.preventDefault();
      setCurrentFiles((prev) => [...prev, ...pastedFiles]);
    }
  };

  const handleRemoveFile = (index: number) => {
    setCurrentFiles((prev) => prev.filter((_, i) => i !== index));
  };

  const updateMentionState = (text: string, cursorPos: number) => {
    const beforeCursor = text.slice(0, cursorPos);
    const match = beforeCursor.match(/@([^\s@]*)$/);

    if (!match) {
      setShowMentionPicker(false);
      setMentionRange(null);
      setMentionActiveIndex(0);
      return;
    }

    // Tự động nhận diện tin nhắn nội bộ khi gõ @

    const query = match[1] ?? "";
    const start = cursorPos - match[0].length;
    const end = cursorPos;
    setMentionRange({ start, end, query });
    setShowMentionPicker(true);
    setMentionActiveIndex(0);
  };

  const handleMentionSelect = (agent: MentionableAgent) => {
    if (!mentionRange) return;

    const currentText = replyText;
    const before = currentText.slice(0, mentionRange.start);
    const after = currentText.slice(mentionRange.end);
    const nextText = `${before}@${agent.name} ${after}`;
    onChangeReplyText(nextText);
    setSelectedMentionIds((prev) => (prev.includes(agent.id) ? prev : [...prev, agent.id]));
    // console.log("agentID:", selectedMentionIds)
    setShowMentionPicker(false);
    setMentionRange(null);
    setMentionActiveIndex(0);

    requestAnimationFrame(() => {
      const textarea = textareaRef.current;
      if (!textarea) return;
      const nextCursor = before.length + agent.name.length + 2;
      textarea.focus();
      textarea.setSelectionRange(nextCursor, nextCursor);
    });
  };

  const handleSelectEmoji = (emoji: string) => {
    onChangeReplyText(replyText + emoji);
    setShowEmojiPicker(false);
  };

  const handleSelectQuickReply = (text: string) => {
    onChangeReplyText(text);
    setShowQuickReplies(false);
  };

  const handleSend = () => {
    forceStopLocalTyping();
    const activeMentionIds = selectedMentionIds.filter((id) => {
      const agent = mentionableAgents.find((a) => a.id === id);
      return agent && replyText.includes(`@${agent.name}`);
    });

    onSendMessage(currentFiles, {
      isInternal: activeMentionIds.length > 0,
      mentionedAgentIds: activeMentionIds,
    });
    setCurrentFiles([]);
    setShowEmojiPicker(false);
    setShowQuickReplies(false);
    setShowMentionPicker(false);
    setMentionRange(null);
    setMentionActiveIndex(0);
    setSelectedMentionIds([]);
    if (fileInputRef.current) {
      fileInputRef.current.value = "";
    }
  };

  const channelType = selectedConversation?.channelType || selectedCard;
  const normalizedChannel = (channelType || "messenger").toLowerCase();

  const viewerAgents = (viewers || [])
    .map((id) => mentionableAgents.find((a) => a.id === id))
    .filter(Boolean);

  const typerAgents = (typers || [])
    .map((id) => mentionableAgents.find((a) => a.id === id))
    .filter(Boolean);

  const getTypingIndicatorText = () => {
    if (typerAgents.length === 0) return "";
    if (typerAgents.length === 1) return `${typerAgents[0]?.name || "Đồng nghiệp"} đang soạn câu trả lời...`;
    if (typerAgents.length === 2) return `${typerAgents[0]?.name || "Đồng nghiệp"} và ${typerAgents[1]?.name || "đồng nghiệp"} đang soạn câu trả lời...`;
    return `${typerAgents.length} đồng nghiệp đang soạn câu trả lời...`;
  };

  let channelIcon = "💬";
  let channelLabel = "Messenger";
  let channelStyle = "bg-sky-500/15 text-sky-400 border-sky-500/20";

  if (normalizedChannel === "email") {
    channelIcon = "✉️"; channelLabel = "Email"; channelStyle = "bg-indigo-500/15 text-indigo-400 border-indigo-500/20";
  } else if (normalizedChannel === "whatsapp") {
    channelIcon = "📞"; channelLabel = "WhatsApp"; channelStyle = "bg-emerald-500/15 text-emerald-400 border-emerald-500/20";
  } else if (normalizedChannel === "phone" || normalizedChannel === "sms") {
    channelIcon = "☎️"; channelLabel = "Phone/SMS"; channelStyle = "bg-rose-500/15 text-rose-400 border-rose-500/20";
  } else if (normalizedChannel.includes("zalo")) {
    channelIcon = "📱"; channelLabel = "Zalo"; channelStyle = "bg-blue-500/15 text-blue-400 border-blue-500/20";
  } else if (normalizedChannel.includes("widget") || normalizedChannel.includes("web")) {
    channelIcon = "🌐"; channelLabel = "Web Widget"; channelStyle = "bg-teal-500/15 text-teal-400 border-teal-500/20";
  }

  if (!selectedConvId) {
    return (
      <section className="flex flex-col bg-[#141822] overflow-hidden">
        <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
          <div className="flex items-center gap-3">
            <div className="flex items-center gap-2">
              <span className="font-semibold text-sm capitalize">Chưa chọn cuộc trò chuyện</span>
            </div>
          </div>
        </div>

        <div className="flex flex-1 items-center justify-center px-6">
          <div className="max-w-md    px-6 py-8 text-center">

            <h3 className="text-base font-semibold text-white">Chọn một cuộc trò chuyện</h3>
            <p className="mt-2 text-xs leading-5 text-slate-400">
              Để bắt đầu đọc và trả lời tin nhắn, hãy chọn một hội thoại từ danh sách bên trái.
            </p>
          </div>
        </div>
      </section>
    );
  }

  return (
    <section className="flex flex-col bg-[#141822] overflow-hidden">
      <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
        <div className="flex items-center gap-3">
          <div className="flex items-center gap-2">
            <span className="font-semibold text-sm capitalize">
              {selectedConversation?.contactName || selectedCard}
            </span>
            <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
          </div>

          <span className={`text-[11px] px-2.5 py-0.5 rounded-full font-medium flex items-center gap-1.5 border ${channelStyle}`}>
            <span>{channelIcon}</span>
            <span>{channelLabel}</span>
            {selectedConversation?.inboxName && (
              <span className="opacity-80 font-normal">• 🏢 {selectedConversation.inboxName}</span>
            )}
          </span>
        </div>

        <div className="flex items-center gap-2">
          {presenceEnabled && viewerAgents.length > 0 && (
            <div className="flex items-center -space-x-1.5 overflow-hidden pr-2 border-r border-white/5 mr-1 py-1">
              {viewerAgents.map((agent) => (
                <img
                  key={agent?.id}
                  src={agent?.avatarUrl || "/default-avatar.png"}
                  alt={agent?.name}
                  title={`${agent?.name || "Đồng nghiệp"} đang xem cuộc hội thoại này`}
                  className="h-5 w-5 rounded-full ring-2 ring-[#171b26] object-cover"
                />
              ))}
            </div>
          )}
          {/* Nút Resolve chỉ hiển thị khi cuộc hội thoại đang Active (khác RESOLVED) */}
          {selectedConversation &&
            selectedConversation.status !== "RESOLVED" &&
            selectedConversation.assignedAgentId === currentUserId && (
              <Button
                type="primary"
                className="bg-emerald-600 hover:bg-emerald-500 border-none text-xs font-semibold rounded-lg h-8 px-3.5 m-auto"
                onClick={async () => {
                  try {
                    await conversationService.updateConversationStatus(selectedConvId, "RESOLVED");
                    await messageService.sendMessage({
                      conversation_id: selectedConvId,
                      direction: "INTERNAL",
                      sender_type: "SYSTEM",
                      sender_id: "system",
                      content: "Cuộc hội thoại đã được đóng bởi Agent",
                      message_type: "SYSTEM",
                      delivery_status: "SENT",
                      is_internal: true
                    });
                  } catch (err) {
                    console.error("Failed to resolve conversation:", err);
                  }
                }}
              >
                Resolve
              </Button>
            )}

          <button className="flex h-8 w-8 items-center justify-center rounded-lg hover:bg-white/5 text-slate-400 hover:text-white">
            ⋮
          </button>

          <button
            onClick={() => alert("Closing session")}
            className="ml-2 rounded-lg bg-white px-3.5 py-1 text-xs font-bold text-slate-900 shadow-sm transition hover:bg-slate-200"
          >
            Close Chat
          </button>
        </div>
      </div>

      <div
        ref={scrollContainerRef}
        className="flex-1 p-6 overflow-y-auto space-y-4 no-scrollbar"
      >
        {/* Sentinel ở đầu: IntersectionObserver sẽ theo dõi div này */}
        <div ref={topSentinelRef} className="h-1" />

        {/* Loading more indicator */}
        {isLoadingMore && (
          <div className="flex items-center justify-center py-2 text-xs text-slate-500">
            <span className="animate-spin mr-2">&#8987;</span> Đang tải thêm tin nhắn...
          </div>
        )}

        {/* "Bạn đã xem hết" khi không còn tin nhắn cũ hơn */}
        {!isLoadingMore && !hasMore && messages.length > 0 && (
          <div className="flex items-center justify-center py-2 text-[10px] text-slate-600">
            ―― Đầu cuộc hội thoại ――
          </div>
        )}

        {isLoadingMessages ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            <span className="animate-spin mr-2">&#8987;</span> Đang tải tin nhắn...
          </div>
        ) : messages.length === 0 ? (
          <div className="flex h-full items-center justify-center text-xs text-slate-500">
            Chưa có tin nhắn nào trong cuộc hội thoại này.
          </div>
        ) : (
          messages.map((msg, index) => {
            const prevMsg = index > 0 ? messages[index - 1] : null;
            const nextMsg = index < messages.length - 1 ? messages[index + 1] : null;

            // Hàm kiểm tra 2 tin nhắn có thực sự cùng người gửi hay không
            const isSameSender = (m1: Message | null, m2: Message | null) => {
              if (!m1 || !m2) return false;
              if (m1.direction !== m2.direction) return false;
              if (m1.sender_type !== m2.sender_type) return false;
              if (m1.sender_id && m2.sender_id && m1.sender_id !== m2.sender_id) return false;
              return true;
            };

            const isSameSenderAsPrev = isSameSender(prevMsg, msg);
            const isSameSenderAsNext = isSameSender(msg, nextMsg);

            // Chỉ hiện Header (Tên & Badge) ở tin nhắn ĐẦU TIÊN của nhóm tin nhắn liên tiếp
            const showSenderHeader = !isSameSenderAsPrev;

            // Chỉ hiện Avatar ở tin nhắn CUỐI CÙNG của nhóm tin nhắn liên tiếp
            const showAvatar = !isSameSenderAsNext;

            return (
              <MessageBubble
                key={msg.id}
                message={msg}
                showSenderHeader={showSenderHeader}
                showAvatar={showAvatar}
                contactAvatarUrl={selectedConversation?.contactAvatarUrl}
                formatTimestamp={formatTimestamp}
                onOpenImageModal={onOpenImageModal}
                onToggleReaction={onToggleReaction}
                onReplyMessage={onReplyMessage}
                onSelectQuotedMessage={onSelectQuotedMessage}
                isHighlighted={msg.id === highlightedMessageId}
                currentUserId={currentUserId}
              />
            );
          })
        )}
        {aiProcessingStep && (
          <div className="flex items-center gap-2.5 py-2.5 px-4 rounded-2xl bg-indigo-950/40 border border-indigo-500/20 text-xs text-indigo-300 w-fit animate-pulse max-w-[65%] rounded-bl-xs shadow-md">
            <span className="inline-block animate-bounce text-sm">🤖</span>
            <span className="font-medium tracking-wide">{aiProcessingStep}</span>
          </div>
        )}

        <div ref={messagesEndRef} />
      </div>
      {selectedConversation?.status === "RESOLVED" ? (
        /* Banner hiển thị khi hội thoại đã đóng */
        <div className="flex flex-col items-center justify-center p-6 bg-slate-900/60 border-t border-white/5 gap-2 text-center">
          <span className="text-slate-400 text-xs font-medium">
            Cuộc hội thoại này đã được đóng. Bạn không thể gửi tin nhắn mới.
          </span>
          <Button
            type="link"
            className="text-sky-400 hover:text-sky-300 font-semibold text-xs p-0 h-auto"
            onClick={async () => {
              try {
                await conversationService.updateConversationStatus(selectedConvId, "AGENT_HANDLED");
                // Gửi thêm 1 tin nhắn hệ thống ghi nhận sự kiện mở lại
                await messageService.sendMessage({
                  conversation_id: selectedConvId,
                  direction: "INTERNAL",
                  sender_type: "SYSTEM",
                  sender_id: "system",
                  content: "Cuộc hội thoại đã được mở lại bởi Agent",
                  message_type: "SYSTEM",
                  delivery_status: "SENT",
                  is_internal: true
                });
              } catch (err) {
                console.error("Failed to reopen conversation:", err);
              }
            }}
          >
            Mở lại cuộc trò chuyện (Reopen)
          </Button>
        </div>
      ) : (
        <div className="border-t border-white/5 p-3 bg-[#0d1017] shrink-0 relative">
          {/* Active Reply Preview Banner */}
          {replyingToMessage && (
            <div className="flex items-center justify-between p-2 mb-2 rounded-xl bg-[#1c2230] border border-indigo-500/30 text-xs text-white shadow-lg animate-in fade-in duration-150">
              <div className="flex flex-col truncate pr-2">
                <div className="flex items-center gap-1.5 text-[11px] font-bold text-indigo-300">
                  <span>💬</span>
                  <span>Đang trả lời {replyingToMessage.sender_name || "khách hàng"}</span>
                </div>
                <div className="truncate text-slate-300/90 italic text-[11px] mt-0.5">
                  "{replyingToMessage.content}"
                </div>
              </div>
              <button
                onClick={onCancelReply}
                className="h-5 w-5 shrink-0 rounded-full hover:bg-white/10 text-slate-400 hover:text-white flex items-center justify-center font-bold text-xs transition cursor-pointer"
                title="Hủy trả lời"
              >
                ✕
              </button>
            </div>
          )}

          {/* Hidden Multiple File Input */}
          <input
            type="file"
            ref={fileInputRef}
            onChange={handleFileChange}
            className="hidden"
            multiple
            accept="image/*,.pdf,.doc,.docx,.png,.jpg,.jpeg,.gif"
          />

          {/* Popovers for Emojis and Quick Replies */}
          <div
            className={`absolute bottom-14 left-3 z-30 shadow-2xl rounded-2xl overflow-hidden border border-white/10 ${showEmojiPicker ? "block" : "hidden"
              }`}
          >
            <EmojiPicker
              theme={Theme.DARK}
              emojiStyle={EmojiStyle.NATIVE}
              searchPlaceHolder="Tìm kiếm emoji..."
              width={320}
              height={380}
              onEmojiClick={(emojiData: EmojiClickData) => {
                handleSelectEmoji(emojiData.emoji);
              }}
            />
          </div>

          {showQuickReplies && (
            <div className="absolute bottom-14 left-10 z-30 bg-[#1a1f2c] border border-white/10 rounded-xl p-2.5 shadow-2xl w-72">
              <div className="text-[11px] text-slate-400 font-semibold mb-2 flex justify-between items-center px-1">
                <span>Câu trả lời nhanh</span>
                <button
                  onClick={() => setShowQuickReplies(false)}
                  className="hover:text-white font-bold"
                >
                  ✕
                </button>
              </div>
              <div className="space-y-1 max-h-48 overflow-y-auto no-scrollbar">
                {QUICK_REPLIES.map((reply, idx) => (
                  <button
                    key={idx}
                    onClick={() => handleSelectQuickReply(reply)}
                    className="w-full text-left text-xs text-slate-300 hover:text-white hover:bg-white/10 p-2 rounded-lg transition border border-transparent hover:border-white/5 truncate"
                  >
                    {reply}
                  </button>
                ))}
              </div>
            </div>
          )}

          {/* Teammate typing indicator */}
          {presenceEnabled && typerAgents.length > 0 && (
            <div className="text-[11px] text-amber-400 py-1 px-3 bg-amber-500/5 rounded-t-lg border-t border-x border-amber-500/10 animate-in slide-in-from-bottom duration-150 flex items-center gap-1.5 mb-[-4px] relative z-10 w-fit ml-2">
              <span className="inline-block h-1.5 w-1.5 rounded-full bg-amber-400 animate-pulse" />
              <span>💬 {getTypingIndicatorText()}</span>
            </div>
          )}

          {/* Sleek Compact Input Card */}
          <div className={[
            "relative flex flex-col rounded-xl bg-[#151923] border transition-all duration-200 p-2 shadow-inner",
            isInternal
              ? "border-amber-500/30 focus-within:border-amber-500/50 focus-within:ring-1 focus-within:ring-amber-500/30"
              : "border-white/10 focus-within:border-sky-500/50 focus-within:ring-1 focus-within:ring-sky-500/30"
          ].join(" ")}>
            {isInternal && selectedMentionIds.length > 0 && (
              <div className="mb-2 flex items-center">
                <span className="ml-auto rounded-full border border-amber-500/20 bg-amber-500/10 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
                  {selectedMentionIds.length} mention
                </span>
              </div>
            )}

            {/* Selected Files Preview Badges (Compact Chips) */}
            {currentFiles.length > 0 && (
              <div className="flex flex-wrap gap-1.5 mb-2 pb-1.5 border-b border-white/5 max-h-24 overflow-y-auto no-scrollbar">
                {currentFiles.map((file, idx) => (
                  <div
                    key={`${file.name}-${idx}`}
                    className="flex items-center gap-1.5 px-2.5 py-1 rounded-md bg-sky-500/15 border border-sky-500/30 text-[11px] text-sky-300 max-w-xs truncate"
                  >
                    <span className="text-xs">📎</span>
                    <span className="truncate font-medium">{file.name}</span>
                    <span className="text-[9px] text-slate-400">
                      ({(file.size / 1024).toFixed(0)}KB)
                    </span>
                    <button
                      onClick={() => handleRemoveFile(idx)}
                      className="text-slate-400 hover:text-red-400 font-bold ml-1"
                      title="Gỡ file"
                    >
                      ✕
                    </button>
                  </div>
                ))}
              </div>
            )}

            <div className="relative">
              {/* Text Area Input */}
              <textarea
                ref={textareaRef}
                value={replyText}
                onChange={(e) => {
                  const nextValue = e.target.value;
                  onChangeReplyText(nextValue);
                  updateMentionState(nextValue, e.currentTarget.selectionStart ?? nextValue.length);
                  handleLocalTyping();
                }}
                onClick={(e) => {
                  updateMentionState(replyText, e.currentTarget.selectionStart ?? replyText.length);
                }}
                onKeyUp={(e) => {
                  if (e.key !== "ArrowDown" && e.key !== "ArrowUp" && e.key !== "Enter") {
                    updateMentionState(replyText, e.currentTarget.selectionStart ?? replyText.length);
                  }
                }}
                onKeyDown={(e) => {
                  if (showMentionPicker && filteredMentionAgents.length > 0) {
                    if (e.key === "ArrowDown") {
                      e.preventDefault();
                      setMentionActiveIndex((prev) => (prev + 1) % filteredMentionAgents.length);
                      return;
                    }
                    if (e.key === "ArrowUp") {
                      e.preventDefault();
                      setMentionActiveIndex(
                        (prev) => (prev - 1 + filteredMentionAgents.length) % filteredMentionAgents.length
                      );
                      return;
                    }
                    if (e.key === "Enter" && !e.shiftKey) {
                      e.preventDefault();
                      handleMentionSelect(filteredMentionAgents[mentionActiveIndex] || filteredMentionAgents[0]);
                      return;
                    }
                    if (e.key === "Escape") {
                      e.preventDefault();
                      setShowMentionPicker(false);
                      setMentionRange(null);
                      return;
                    }
                  }

                  if (e.key === "Enter" && !e.shiftKey) {
                    e.preventDefault();
                    handleSend();
                  }
                }}
                onPaste={handlePaste}
                placeholder={
                  isInternal
                    ? "Nhập ghi chú nội bộ... (Gõ @ để nhắc đến đồng nghiệp)"
                    : "Nhập câu trả lời... (Nhấn Enter để gửi)"
                }
                rows={2}
                className="w-full bg-transparent p-1 text-xs placeholder-slate-500 outline-none resize-none text-white leading-relaxed no-scrollbar"
              />

              <MentionAutocomplete
                visible={showMentionPicker && filteredMentionAgents.length > 0}
                agents={filteredMentionAgents}
                activeIndex={mentionActiveIndex}
                onSelect={handleMentionSelect}
              />
            </div>

            {/* Bottom Toolbar & Action Buttons */}
            <div className="flex justify-between items-center pt-1 mt-1 border-t border-white/5">
              <div className="flex items-center gap-1">
                <button
                  onClick={() => fileInputRef.current?.click()}
                  className="flex items-center gap-1 px-2 py-1 rounded-lg text-slate-400 hover:text-white hover:bg-white/10 text-xs transition cursor-pointer"
                  title="Đính kèm tệp tin"
                >
                  <span>📎</span>
                  <span className="text-[11px] font-medium hidden sm:inline">Đính kèm</span>
                </button>

                <button
                  onClick={() => {
                    setShowEmojiPicker(!showEmojiPicker);
                    setShowQuickReplies(false);
                  }}
                  className="h-7 w-7 rounded-lg text-slate-400 hover:text-yellow-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
                  title="Emoji"
                >
                  🙂
                </button>

                <button
                  onClick={() => {
                    setShowQuickReplies(!showQuickReplies);
                    setShowEmojiPicker(false);
                  }}
                  className="h-7 w-7 rounded-lg text-slate-400 hover:text-sky-400 hover:bg-white/10 flex items-center justify-center text-xs transition cursor-pointer"
                  title="Câu trả lời nhanh"
                >
                  💡
                </button>
              </div>

              <button
                onClick={handleSend}
                disabled={!replyText.trim() && currentFiles.length === 0}
                className={[
                  "h-7 px-3.5 rounded-lg text-xs font-bold transition flex items-center gap-1 cursor-pointer active:scale-95 shadow-sm",
                  replyText.trim() || currentFiles.length > 0
                    ? isInternal
                      ? "bg-amber-500 text-white hover:bg-amber-400 shadow-amber-500/20"
                      : "bg-sky-500 text-white hover:bg-sky-400 shadow-sky-500/20"
                    : "bg-white/5 text-slate-500 cursor-not-allowed",
                ].join(" ")}
              >
                <span>{isInternal ? "Lưu note" : "Gửi"}</span>
                <span className="text-[10px]">➔</span>
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}

