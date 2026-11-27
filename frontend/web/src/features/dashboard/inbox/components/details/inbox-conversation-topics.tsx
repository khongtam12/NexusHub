"use client";

import { useEffect, useState } from "react";
import { EntityTagsTab } from "@/components/crm/entity-tags-tab";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { tagService } from "@/services/tag.service";
import { CONVERSATION_TAGS_CHANGED } from "@/features/dashboard/macros/hooks/use-macro-runner";

const listAssignedTags = (id: string) => tagService.listTagsForEntity("CONVERSATION", id);
const assignTag = (id: string, tagId: string, createdBy?: string) =>
  tagService.assignTag(tagId, "CONVERSATION", id, createdBy);
const unassignTag = (id: string, tagId: string) => tagService.unassignTag(tagId, "CONVERSATION", id);

export function InboxConversationTopics({ conversationId }: { conversationId: string }) {
  // Tải lại khi tag của hội thoại bị đổi từ nơi khác (ví dụ action "Gắn tag" của macro).
  const [reloadKey, setReloadKey] = useState(0);

  useEffect(() => {
    const handler = (event: Event) => {
      const detail = (event as CustomEvent<{ conversationId?: string }>).detail;
      if (detail?.conversationId === conversationId) setReloadKey((key) => key + 1);
    };
    window.addEventListener(CONVERSATION_TAGS_CHANGED, handler);
    return () => window.removeEventListener(CONVERSATION_TAGS_CHANGED, handler);
  }, [conversationId]);

  return (
    <div className="shrink-0">
      <CrmAntdProvider>
        <EntityTagsTab
          key={reloadKey}
          entityType="CONVERSATION"
          entityId={conversationId}
          listAssignedTags={listAssignedTags}
          assignTag={assignTag}
          unassignTag={unassignTag}
          compact
        />
      </CrmAntdProvider>
    </div>
  );
}
