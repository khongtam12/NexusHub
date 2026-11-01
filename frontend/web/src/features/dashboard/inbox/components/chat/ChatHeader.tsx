"use client";

import { ConversationDetailItem, conversationService } from "@/services/conversation.service";
import { messageService } from "@/services/message.service";
import { Button } from "antd";
import { Avatar } from "@/components/ui/avatar";

interface ChannelBadge {
  icon: string;
  label: string;
  style: string;
}

interface ChatHeaderProps {
  selectedConvId: string;
  selectedCard: string;
  selectedConversation: ConversationDetailItem | null;
  channelBadge: ChannelBadge;
  viewerAgents: Array<{ id?: string; name?: string; avatarUrl?: string } | undefined>;
  currentUserId?: string;
  presenceEnabled?: boolean;
}

const cleanEmailDisplayName = (value?: string | null) => {
  if (!value) return "";
  return value.includes("<")
    ? value.slice(0, value.indexOf("<")).replace(/^"|"$/g, "").trim()
    : value.replace(/^"|"$/g, "").trim();
};

export function ChatHeader({
  selectedConvId,
  selectedCard,
  selectedConversation,
  channelBadge,
  viewerAgents,
  currentUserId,
  presenceEnabled = true,
}: ChatHeaderProps) {
  const { icon: channelIcon, label: channelLabel, style: channelStyle } = channelBadge;
  const displayName =
    cleanEmailDisplayName(selectedConversation?.contactName) ||
    selectedConversation?.contactEmail ||
    selectedCard;

  return (
    <div className="flex items-center justify-between border-b border-white/5 px-6 py-3.5 bg-[#171b26] shrink-0">
      <div className="flex items-center gap-3">
        <div className="flex items-center gap-2">
          <span className="font-semibold text-sm capitalize">
            {displayName}
          </span>
          <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
        </div>

        <span
          className={`text-[11px] px-2.5 py-0.5 rounded-full font-medium flex items-center gap-1.5 border ${channelStyle}`}
        >
          <span>{channelIcon}</span>
          <span>{channelLabel}</span>
          {selectedConversation?.inboxName && (
            <span className="opacity-80 font-normal">
              • 🏢 {selectedConversation.inboxName}
            </span>
          )}
        </span>
      </div>

      <div className="flex items-center gap-2">
        {/* Viewer avatars */}
        {presenceEnabled && viewerAgents.length > 0 && (
          <div className="flex items-center -space-x-1.5 overflow-hidden pr-2 border-r border-white/5 mr-1 py-1">
            {viewerAgents.map((agent) => (
              <span
                key={agent?.id}
                title={`${agent?.name || "A teammate"} is viewing this conversation`}
                className="inline-flex"
              >
                <Avatar
                  src={agent?.avatarUrl}
                  name={agent?.name}
                  seed={agent?.id}
                  size={20}
                  className="ring-2 ring-[#171b26]"
                />
              </span>
            ))}
          </div>
        )}

        {/* Nút Resolve — chỉ hiện khi cuộc hội thoại đang Active và agent đang xử lý */}
        {selectedConversation &&
          selectedConversation.status !== "RESOLVED" &&
          selectedConversation.assignedAgentId === currentUserId && (
            <Button
              type="primary"
              className="bg-emerald-600 hover:bg-emerald-500 border-none text-xs font-semibold rounded-lg h-8 px-3.5 m-auto"
              onClick={async () => {
                try {
                  await conversationService.updateConversationStatus(
                    selectedConvId,
                    "RESOLVED"
                  );
                  await messageService.sendMessage({
                    conversation_id: selectedConvId,
                    direction: "INTERNAL",
                    sender_type: "SYSTEM",
                    sender_id: "system",
                    content: "Conversation was closed by an agent",
                    message_type: "SYSTEM",
                    delivery_status: "SENT",
                    is_internal: true,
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
  );
}
