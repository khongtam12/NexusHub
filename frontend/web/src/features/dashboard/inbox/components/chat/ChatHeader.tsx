"use client";

import type { ReactNode } from "react";
import { ConversationDetailItem } from "@/services/conversation.service";
import { resolveConversation } from "../../utils/resolve-conversation";
import { Avatar } from "@/components/ui/avatar";
import { TicketBadge } from "@/features/dashboard/tickets/components/ticket-badge";

interface ChannelBadge {
  icon: ReactNode;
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
  isDetailsOpen?: boolean;
  onToggleDetails?: () => void;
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
  isDetailsOpen = true,
  onToggleDetails,
}: ChatHeaderProps) {
  const { icon: channelIcon, label: channelLabel, style: channelStyle } = channelBadge;
  const displayName =
    cleanEmailDisplayName(selectedConversation?.contactName) ||
    selectedConversation?.contactEmail ||
    selectedCard;

  return (
    <div className="flex items-center justify-between gap-3 border-b border-white/[0.06] px-5 py-3 bg-[#161B26] shrink-0">
      <div className="flex items-center gap-2.5 min-w-0 flex-wrap">
        <div className="flex items-center gap-2 min-w-0">
          <span className="font-semibold text-sm text-slate-100 truncate">
            {displayName}
          </span>
          <span className="h-2 w-2 rounded-full bg-emerald-400 shrink-0" title="Active" />
        </div>

        <span
          className={`text-[11px] px-2.5 py-0.5 rounded-full font-medium flex items-center gap-1.5 border shrink-0 ${channelStyle}`}
        >
          <span>{channelIcon}</span>
          <span>{channelLabel}</span>
          {selectedConversation?.inboxName && (
            <span className="opacity-80 font-normal">
              • 🏢 {selectedConversation.inboxName}
            </span>
          )}
        </span>

        <TicketBadge ticket={selectedConversation?.ticket} />

        {selectedConversation?.outboundCampaignName && (
          <span
            title="Conversation started from an Outbound campaign"
            className="text-[11px] px-2.5 py-0.5 rounded-full font-medium border border-violet-500/30 bg-violet-500/10 text-violet-300 shrink-0"
          >
            Campaign: {selectedConversation.outboundCampaignName}
          </span>
        )}
      </div>

      <div className="flex items-center gap-2 shrink-0">
        {/* Viewer avatars */}
        {presenceEnabled && viewerAgents.length > 0 && (
          <div className="flex items-center -space-x-1.5 overflow-hidden pr-2 border-r border-white/[0.07] mr-0.5 py-1">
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
                  className="ring-2 ring-[#161B26]"
                />
              </span>
            ))}
          </div>
        )}

        {/* Resolve button — shown only when active and assigned to current agent */}
        {selectedConversation &&
          selectedConversation.status !== "RESOLVED" &&
          selectedConversation.assignedAgentId === currentUserId && (
            <button
              type="button"
              className="inline-flex items-center gap-1.5 rounded-lg bg-emerald-600 hover:bg-emerald-500 active:scale-[0.98] text-white text-xs font-semibold h-8 px-3.5 transition shadow-xs shadow-emerald-950/50 cursor-pointer"
              onClick={async () => {
                try {
                  await resolveConversation(selectedConvId);
                } catch (err) {
                  console.error("Failed to resolve conversation:", err);
                }
              }}
            >
              <span>✓</span>
              <span>Resolve</span>
            </button>
          )}

        {onToggleDetails && (
          <button
            type="button"
            onClick={onToggleDetails}
            title={isDetailsOpen ? "Hide details sidebar" : "Show details sidebar"}
            aria-label={isDetailsOpen ? "Hide details sidebar" : "Show details sidebar"}
            className={[
              "flex h-8 w-8 items-center justify-center rounded-lg transition cursor-pointer",
              isDetailsOpen
                ? "text-slate-300 hover:bg-white/[0.07] hover:text-white"
                : "text-blue-400 bg-blue-500/10 hover:bg-blue-500/20",
            ].join(" ")}
          >
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.75" className="h-4 w-4">
              <rect x="3" y="4" width="18" height="16" rx="2" />
              <path d="M15 4v16" />
            </svg>
          </button>
        )}

        <button
          type="button"
          disabled
          title="More actions coming soon"
          className="flex h-8 w-8 items-center justify-center rounded-lg text-slate-600 cursor-not-allowed"
        >
          ⋮
        </button>
      </div>
    </div>
  );
}
