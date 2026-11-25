import type { TeamInboxItem } from "@/services/conversation.service";

export const ARCHIVED_INBOX_LABEL = "Archived inbox";

export interface TeamInboxOption {
  value: string;
  label: string;
}

export function teamInboxOptions(
  teamInboxes: TeamInboxItem[],
  keepIds: Iterable<string | null | undefined> = [],
): TeamInboxOption[] {
  const known = new Set(teamInboxes.map((inbox) => inbox.id));
  const options: TeamInboxOption[] = teamInboxes.map((inbox) => ({ value: inbox.id, label: inbox.name }));
  for (const id of new Set(keepIds)) {
    if (id && !known.has(id)) {
      options.push({ value: id, label: ARCHIVED_INBOX_LABEL });
    }
  }
  return options;
}
