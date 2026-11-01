"use client";

import { EntityTagsTab } from "@/components/crm/entity-tags-tab";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { tagService } from "@/services/tag.service";

const listAssignedTags = (id: string) => tagService.listTagsForEntity("CONVERSATION", id);
const assignTag = (id: string, tagId: string, createdBy?: string) =>
  tagService.assignTag(tagId, "CONVERSATION", id, createdBy);
const unassignTag = (id: string, tagId: string) => tagService.unassignTag(tagId, "CONVERSATION", id);

export function InboxConversationTopics({ conversationId }: { conversationId: string }) {
  return (
    <CrmAntdProvider>
      <EntityTagsTab
        entityType="CONVERSATION"
        entityId={conversationId}
        listAssignedTags={listAssignedTags}
        assignTag={assignTag}
        unassignTag={unassignTag}
      />
    </CrmAntdProvider>
  );
}
