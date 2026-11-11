import { CardChannel } from "../components/conversation-list";
import type { ChannelViewKey } from "@/services/conversation.service";

export type { CardChannel };

export type InboxCategoryKind = "preset" | "team";

export type InboxPresetCategoryId =
  | "assigned_to_me"
  | "mentions"
  | "created_by_you"
  | "unassigned"
  | "needs_teammate_input"
  | "escalated_handoff"
  | "pending_snoozed"
  | "messenger"
  | "email"
  | "whatsapp"
  | "phone"
  | "all_conversations"
  | "sla_warning"
  | "tickets"
  | "resolved"
  | "spam";

export type InboxCategory =
  | {
      kind: "preset";
      id: InboxPresetCategoryId;
    }
  | {
      kind: "team";
      id: string;
    };

export type InboxCategoryInfo = {
  raw: string;
  normalized: string;
  teamInboxId: string | null;
  isTeamInbox: boolean;
  isAssignedToMe: boolean;
  isMentions: boolean;
  isUnassigned: boolean;
  isResolved: boolean;
  isSpam: boolean;
  isAll: boolean;
  isSlaWarning: boolean;
  isTickets: boolean;
  channelView: ChannelViewKey | null;
  isNeedsInput: boolean;
  isEscalated: boolean;
  isComingSoon: boolean;
};
