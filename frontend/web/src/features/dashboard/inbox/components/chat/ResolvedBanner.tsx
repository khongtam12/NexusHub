"use client";

import { conversationService } from "@/services/conversation.service";
import { messageService } from "@/services/message.service";
import { Button } from "antd";
import { useRef, useState } from "react";
import { ApiError } from "@/services/api";

interface ResolvedBannerProps {
  selectedConvId: string;
  onStatusChanged: (id: string, status: string) => void;
}

export function ResolvedBanner({ selectedConvId, onStatusChanged }: ResolvedBannerProps) {
  const inFlight = useRef(false);
  const [pending, setPending] = useState(false);
  const [error, setError] = useState("");
  return (
    <div className="flex flex-col items-center justify-center p-6 bg-slate-900/60 border-t border-white/5 gap-2 text-center">
      <span className="text-slate-400 text-xs font-medium">
        This conversation is closed. You cannot send new messages.
      </span>
      <Button
        type="link"
        loading={pending}
        disabled={pending}
        className="text-sky-400 hover:text-sky-300 font-semibold text-xs p-0 h-auto"
        onClick={async () => {
          if (inFlight.current) return;
          inFlight.current = true;
          setPending(true);
          setError("");
          try {
            await conversationService.updateConversationStatus(
              selectedConvId,
              "AGENT_HANDLED"
            );
            onStatusChanged(selectedConvId, "AGENT_HANDLED");
            void messageService.sendMessage({
              conversation_id: selectedConvId,
              direction: "INTERNAL",
              sender_type: "SYSTEM",
              sender_id: "system",
              content: "Conversation was reopened by an agent",
              message_type: "SYSTEM",
              delivery_status: "SENT",
              is_internal: true,
            }).catch(err => console.error("Failed to post reopen notice:", err));
          } catch (err) {
            if (err instanceof ApiError && err.code === "INVALID_STATUS_TRANSITION") {
              const current = await conversationService.getConversationById(selectedConvId);
              if (current?.status) onStatusChanged(selectedConvId, current.status);
              if (current?.status && current.status !== "RESOLVED") return;
            }
            setError("Could not reopen this conversation. Please try again.");
          } finally {
            inFlight.current = false;
            setPending(false);
          }
        }}
      >
        Reopen conversation
      </Button>
      {error && <span role="alert" className="text-xs text-red-400">{error}</span>}
    </div>
  );
}
