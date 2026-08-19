"use client";

import { EntityAttributesTab } from "@/components/crm/entity-attributes-tab";
import { contactService, type AttributeValue } from "@/services/contact.service";

interface ContactAttributesTabProps {
  contactId: string;
  values: Record<string, AttributeValue>;
  onSaved: () => void;
}

export function ContactAttributesTab({ contactId, values, onSaved }: ContactAttributesTabProps) {
  return (
    <EntityAttributesTab
      entityType="CONTACT"
      entityId={contactId}
      values={values}
      updateAttributes={(id, attrs) => contactService.updateAttributes(id, attrs)}
      onSaved={onSaved}
    />
  );
}
