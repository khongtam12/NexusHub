import { ConversationListItem } from "@/services/conversation.service";

export interface ConversationFeedGroup {
  dateLabel: string;
  items: ConversationListItem[];
}

function dayKey(iso?: string): string {
  const date = iso ? new Date(iso) : null;
  if (!date || isNaN(date.getTime())) return "unknown";
  return date.toISOString().slice(0, 10);
}

function formatDateLabel(key: string): string {
  if (key === "unknown") return "Earlier";
  const date = new Date(`${key}T00:00:00`);
  return date.toLocaleDateString("en-US", { month: "long", day: "numeric", year: "numeric" });
}

export function groupConversationsByDay(conversations: ConversationListItem[]): ConversationFeedGroup[] {
  const map = new Map<string, ConversationListItem[]>();

  for (const conv of conversations) {
    const key = dayKey(conv.lastMessageSentAt || conv.createdAt);
    const list = map.get(key);
    if (list) {
      list.push(conv);
    } else {
      map.set(key, [conv]);
    }
  }

  return Array.from(map.entries())
    .sort(([a], [b]) => (a < b ? 1 : a > b ? -1 : 0))
    .map(([key, items]) => ({ dateLabel: formatDateLabel(key), items }));
}
