import { ConversationListItem, type ChannelViewKey } from "@/services/conversation.service";
import {
  CardChannel,
  InboxCategory,
  InboxCategoryInfo,
  InboxPresetCategoryId,
} from "../types/inbox.types";
import { SIDEBAR_SECTIONS } from "../config/sidebar-config";
import { resolveMessageTimestamp } from "@/services/message.service";
import { slaTone } from "@/features/dashboard/slas/utils/sla-state";

function conversationActivityMs(conversation: ConversationListItem): number {
  const resolved = resolveMessageTimestamp(
    conversation.lastMessageSentAt,
    conversation.createdAt || conversation.updatedAt
  );
  const parsed = Date.parse(resolved);
  return Number.isNaN(parsed) ? 0 : parsed;
}

export function sortConversationsByLastActivity(
  conversations: ConversationListItem[]
): ConversationListItem[] {
  return [...conversations].sort((left, right) => {
    const activityDifference = conversationActivityMs(right) - conversationActivityMs(left);
    if (activityDifference !== 0) return activityDifference;
    return right.id.localeCompare(left.id);
  });
}

export function keepsServerOrder(view: InboxCategoryInfo): boolean {
  return view.isSlaWarning || view.isTickets || view.isEscalated;
}

export function formatLastMessagePreview(content?: string) {
  const text = content?.trim();
  if (!text) return "No messages yet";

  const lower = text.toLowerCase();
  if (lower === "[unsupported instagram message]") return "Viewable only in Instagram";
  if (lower === "[unsupported facebook message]" || lower === "[unsupported content]") {
    return "Viewable only in original app";
  }
  if (lower === "[sticker]") return "Sent a sticker";
  if (lower === "[image]") return "Sent an image";
  if (lower === "[video]") return "Sent a video";
  if (lower === "[audio]" || lower === "[voice]" || lower === "[voice message]") return "Sent an audio message";
  if (lower === "[attachment]" || lower === "[file]") return "Sent an attachment";

  const socialAttachmentMatch = text.match(/^\[(?:Facebook|Instagram)\s+(.+?)\s+attachment\]$/i);
  if (!socialAttachmentMatch) return text;

  const type = socialAttachmentMatch[1]?.toLowerCase();
  if (type === "sticker") return "Sent a sticker";
  if (type === "image") return "Sent an image";
  if (type === "video") return "Sent a video";
  if (type === "audio") return "Sent an audio message";
  return "Sent an attachment";
}

export function getInboxCategoryLabel(category: InboxCategory): string {
  if (category.kind === "team") {
    return "Team Inbox";
  }
  for (const section of SIDEBAR_SECTIONS) {
    const match = section.items.find(
      (item) => item.category.kind === "preset" && item.category.id === category.id
    );
    if (match) return match.label;
  }
  return "Inbox";
}

export function formatTimestamp(isoString?: string, timeZone: string = "Asia/Ho_Chi_Minh"): string {
  if (!isoString) return "";

  let formattedIso = isoString;
  if (!isoString.endsWith("Z") && !isoString.includes("+") && !isoString.includes("Z")) {
    formattedIso = isoString + "Z";
  }

  const date = new Date(formattedIso);
  if (isNaN(date.getTime())) return isoString;

  try {
    const formatter = new Intl.DateTimeFormat("vi-VN", {
      timeZone: timeZone,
      hour: "2-digit",
      minute: "2-digit",
      day: "2-digit",
      month: "2-digit",
      hour12: false,
    });

    const parts = formatter.formatToParts(date);
    const getPart = (type: string) => parts.find((p) => p.type === type)?.value || "";
    return `${getPart("hour")}:${getPart("minute")} (${getPart("day")}/${getPart("month")})`;
  } catch {
    const hours = date.getHours().toString().padStart(2, "0");
    const minutes = date.getMinutes().toString().padStart(2, "0");
    const day = date.getDate().toString().padStart(2, "0");
    const month = (date.getMonth() + 1).toString().padStart(2, "0");
    return `${hours}:${minutes} (${day}/${month})`;
  }
}

export function formatRelativeTime(isoString?: string): string {
  if (!isoString) return "";
  const date = new Date(isoString);
  if (isNaN(date.getTime())) return isoString;

  const diffMs = Date.now() - date.getTime();
  const diffSec = Math.floor(diffMs / 1000);
  if (diffSec < 60) return "just now";

  const diffMin = Math.floor(diffSec / 60);
  if (diffMin < 60) return `${diffMin}m ago`;

  const diffHour = Math.floor(diffMin / 60);
  if (diffHour < 24) return `${diffHour}h ago`;

  const diffDay = Math.floor(diffHour / 24);
  if (diffDay < 30) return `${diffDay}d ago`;

  const diffMonth = Math.floor(diffDay / 30);
  if (diffMonth < 12) return `${diffMonth}mth ago`;

  const diffYear = Math.floor(diffMonth / 12);
  return `${diffYear}y ago`;
}

export function toCardChannel(channelType?: string): CardChannel {
  const normalized = (channelType || "messenger").toLowerCase();
  if (normalized === "email") return "email";
  if (normalized === "whatsapp") return "whatsapp";
  if (normalized === "phone") return "phone";
  return "messenger";
}

export const DEFAULT_INBOX_CATEGORY: InboxCategory = {
  kind: "preset",
  id: "assigned_to_me",
};

const PRESET_LABEL_TO_ID: Record<string, InboxPresetCategoryId> = {
  "your inbox": "assigned_to_me",
  "assigned to me": "assigned_to_me",
  mentions: "mentions",
  "created by you": "created_by_you",
  unassigned: "unassigned",
  "needs teammate input": "needs_teammate_input",
  "escalated & handoff": "escalated_handoff",
  pending: "pending_snoozed",
  "pending & snoozed": "pending_snoozed",
  messenger: "messenger",
  email: "email",
  "whatsapp & social": "whatsapp",
  whatsapp: "whatsapp",
  "phone & sms": "phone",
  phone: "phone",
  "all": "all_conversations",
  "all conversations": "all_conversations",
  "sla warning": "sla_warning",
  tickets: "tickets",
  resolved: "resolved",
  "resolved & archived": "resolved",
  spam: "spam",
  "spam & trash": "spam",
};

export function isInboxCategory(value: unknown): value is InboxCategory {
  if (!value || typeof value !== "object" || !("kind" in value) || !("id" in value)) {
    return false;
  }

  const candidate = value as InboxCategory;
  if (candidate.kind === "team") {
    return typeof candidate.id === "string" && isUuidLike(candidate.id);
  }

  if (candidate.kind === "preset") {
    return Object.values(PRESET_LABEL_TO_ID).includes(candidate.id as InboxPresetCategoryId);
  }

  return false;
}

export function isSameInboxCategory(a: InboxCategory, b: InboxCategory): boolean {
  return a.kind === b.kind && a.id === b.id;
}

export function getInboxCategoryStorageValue(category: InboxCategory): string {
  return JSON.stringify(category);
}

export function parseInboxCategory(rawValue: string | null | undefined): InboxCategory | null {
  if (!rawValue) return null;

  try {
    const parsed = JSON.parse(rawValue);
    if (isInboxCategory(parsed)) {
      return parsed;
    }
  } catch {
    // Not JSON, fall through to legacy string parsing.
  }

  const raw = rawValue.trim();
  const normalized = raw.toLowerCase();

  if (normalized.startsWith("inbox:")) {
    const legacyInboxId = raw.slice("inbox:".length);
    if (!isUuidLike(legacyInboxId)) {
      return null;
    }

    return {
      kind: "team",
      id: legacyInboxId,
    };
  }

  const presetId = PRESET_LABEL_TO_ID[normalized];
  if (presetId) {
    return {
      kind: "preset",
      id: presetId,
    };
  }

  return null;
}

function isUuidLike(value: string): boolean {
  return /^[0-9a-f]{8}-[0-9a-f]{4}-[1-5][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(value);
}

export const CHANNEL_VIEW_TYPES: Record<ChannelViewKey, string[]> = {
  messenger: ["WEB_WIDGET"],
  email: ["EMAIL"],
  whatsapp: ["FB_MESSENGER", "INSTAGRAM", "TELEGRAM", "ZALO_BOT"],
};

const COMING_SOON_PRESETS = new Set<string>(
  SIDEBAR_SECTIONS.flatMap((section) => section.items)
    .filter((item) => item.comingSoon && item.category.kind === "preset")
    .map((item) => item.category.id)
);

export function isComingSoonCategory(category: InboxCategory): boolean {
  return category.kind === "preset" && COMING_SOON_PRESETS.has(category.id);
}

function toChannelView(category: InboxCategory): ChannelViewKey | null {
  if (category.kind !== "preset") return null;
  return category.id in CHANNEL_VIEW_TYPES ? (category.id as ChannelViewKey) : null;
}

export function getInboxCategoryInfo(category: InboxCategory): InboxCategoryInfo {
  const raw = category.kind === "team" ? `team:${category.id}` : `preset:${category.id}`;
  const normalized = raw.trim().toLowerCase();
  const isTeamInbox = category.kind === "team";

  return {
    raw,
    normalized,
    teamInboxId: isTeamInbox ? category.id : null,
    isTeamInbox,
    isAssignedToMe: category.kind === "preset" && category.id === "assigned_to_me",
    isMentions: category.kind === "preset" && category.id === "mentions",
    isUnassigned: category.kind === "preset" && category.id === "unassigned",
    isResolved: category.kind === "preset" && category.id === "resolved",
    isSpam: category.kind === "preset" && category.id === "spam",
    isAll: category.kind === "preset" && category.id === "all_conversations",
    isSlaWarning: category.kind === "preset" && category.id === "sla_warning",
    isTickets: category.kind === "preset" && category.id === "tickets",
    channelView: toChannelView(category),
    isNeedsInput: category.kind === "preset" && category.id === "needs_teammate_input",
    isEscalated: category.kind === "preset" && category.id === "escalated_handoff",
    isComingSoon: isComingSoonCategory(category),
  };
}

export function conversationMatchesInboxView(
  conversation: Partial<ConversationListItem>,
  view: InboxCategoryInfo,
  currentAgentId: string
): boolean {
  const status = (conversation.status || "").toUpperCase();
  const assignedAgentId = conversation.assignedAgentId || "";
  const inboxId = conversation.inboxId || "";
  const isSpam = Boolean(conversation.isSpam) || status === "SPAM";
  if (view.isComingSoon) {
    return false;
  }
  if (view.isTickets) {
    return Boolean(conversation.ticket);
  }
  if (view.channelView) {
    return (
      status === "AGENT_HANDLED" &&
      assignedAgentId === currentAgentId &&
      CHANNEL_VIEW_TYPES[view.channelView].includes((conversation.channelType || "").toUpperCase())
    );
  }
  if (view.isResolved) {
    return status === "RESOLVED";
  }
  if (status === "RESOLVED") {
    return false;
  }
  if (view.isSlaWarning) {
    const sla = conversation.sla;
    return sla ? slaTone(sla, Date.now()) !== "ok" : false;
  }
  if (view.isNeedsInput) {
    return status === "BOT_HANDLED" && !isSpam;
  }
  if (view.isEscalated) {
    return Boolean(conversation.lastHandoffAt) && !isSpam;
  }
  if (view.isTeamInbox) {
    return Boolean(view.teamInboxId) && inboxId === view.teamInboxId;
  }
  if (view.isAssignedToMe) {
    return assignedAgentId === currentAgentId;
  }
  if (view.isMentions) {
    return false;
  }
  if (view.isUnassigned) {
    return !assignedAgentId;
  }
  if (view.isSpam) {
    return isSpam;
  }
  if (view.isAll) {
    return status !== "RESOLVED" && !isSpam;
  }
  return true;
}

export function reconcileConversationInVisibleList(
  prevList: ConversationListItem[],
  conversationId: string,
  view: InboxCategoryInfo,
  currentAgentId: string,
  updater: (current: ConversationListItem | undefined) => ConversationListItem | null
): ConversationListItem[] {
  const current = prevList.find((item) => item.id === conversationId);
  const next = updater(current);

  if (!next) {
    return prevList.filter((item) => item.id !== conversationId);
  }

  const matches = view.isMentions
    ? !!current
    : conversationMatchesInboxView(next, view, currentAgentId);

  if (!matches) {
    return prevList.filter((item) => item.id !== conversationId);
  }

  if (current) {
    if (view.isMentions) {
      next.lastMessageContent = current.lastMessageContent;
    }
    if (keepsServerOrder(view)) {
      return prevList.map((item) => (item.id === conversationId ? next : item));
    }
    const remaining = prevList.filter((item) => item.id !== conversationId);
    return sortConversationsByLastActivity([next, ...remaining]);
  }

  if (keepsServerOrder(view)) {
    return [next, ...prevList];
  }
  return sortConversationsByLastActivity([next, ...prevList]);
}
