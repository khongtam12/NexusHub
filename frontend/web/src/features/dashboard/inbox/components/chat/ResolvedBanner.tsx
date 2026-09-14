"use client";

import { conversationService } from "@/services/conversation.service";
import { messageService } from "@/services/message.service";
import { Button } from "antd";

interface ResolvedBannerProps {
  selectedConvId: string;
}

export function ResolvedBanner({ selectedConvId }: ResolvedBannerProps) {
  return (
    <div className="flex flex-col items-center justify-center p-6 bg-slate-900/60 border-t border-white/5 gap-2 text-center">
      <span className="text-slate-400 text-xs font-medium">
        This conversation is closed. You cannot send new messages.
      </span>
      <Button
        type="link"
        className="text-sky-400 hover:text-sky-300 font-semibold text-xs p-0 h-auto"
        onClick={async () => {
          try {
            await conversationService.updateConversationStatus(
              selectedConvId,
              "AGENT_HANDLED"
            );
            await messageService.sendMessage({
              conversation_id: selectedConvId,
              direction: "INTERNAL",
              sender_type: "SYSTEM",
              sender_id: "system",
                    content: "Conversation was reopened by an agent",
              message_type: "SYSTEM",
              delivery_status: "SENT",
              is_internal: true,
            });
          } catch (err) {
            console.error("Failed to reopen conversation:", err);
          }
        }}
      >
        Reopen conversation
      </Button>
    </div>
  );
}
