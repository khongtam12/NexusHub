"use client";

import { EntityTagsTab } from "@/components/crm/entity-tags-tab";
import { contactService } from "@/services/contact.service";

interface ContactTagsTabProps {
  contactId: string;
  onChanged: () => void;
}

export function ContactTagsTab({ contactId, onChanged }: ContactTagsTabProps) {
  return (
    <EntityTagsTab
      entityType="CONTACT"
      entityId={contactId}
      listAssignedTags={(id) => contactService.listContactTags(id)}
      assignTag={(id, tagId, createdBy) => contactService.assignTag(id, tagId, createdBy)}
      unassignTag={(id, tagId) => contactService.unassignTag(id, tagId)}
      onChanged={onChanged}
    />
  );
}
