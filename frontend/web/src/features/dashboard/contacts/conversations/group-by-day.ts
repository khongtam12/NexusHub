import type { ConversationListItem } from "@/services/conversation.service";
import { formatWorkspaceTimestamp, workspaceDayKey } from "@/utils/workspace-time";

export interface ConversationFeedGroup {
  dateLabel: string;
  items: ConversationListItem[];
}

function formatDateLabel(key: string): string {
  if (key === "unknown") return "Earlier";
  return formatWorkspaceTimestamp(key, "UTC", "en-US", { month: "long", day: "numeric", year: "numeric" });
}

export function groupConversationsByDay(conversations: ConversationListItem[], timeZone: string): ConversationFeedGroup[] {
  const map = new Map<string, ConversationListItem[]>();

  for (const conv of conversations) {
    const key = workspaceDayKey(conv.lastMessageSentAt, timeZone)
      ?? workspaceDayKey(conv.createdAt, timeZone)
      ?? "unknown";
    const list = map.get(key);
    if (list) {
      list.push(conv);
    } else {
      map.set(key, [conv]);
    }
  }

  return Array.from(map.entries())
    .sort(([a], [b]) => (a === "unknown" ? 1 : b === "unknown" ? -1 : b.localeCompare(a)))
    .map(([key, items]) => ({ dateLabel: formatDateLabel(key), items }));
}
