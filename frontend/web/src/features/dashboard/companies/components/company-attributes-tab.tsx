"use client";

import { EntityAttributesTab } from "@/components/crm/entity-attributes-tab";
import { companyService } from "@/services/company.service";
import type { AttributeValue } from "@/services/contact.service";

interface CompanyAttributesTabProps {
  companyId: string;
  values: Record<string, AttributeValue>;
  onSaved: () => void;
}

export function CompanyAttributesTab({ companyId, values, onSaved }: CompanyAttributesTabProps) {
  return (
    <EntityAttributesTab
      entityType="COMPANY"
      entityId={companyId}
      values={values}
      updateAttributes={(id, attrs) => companyService.updateAttributes(id, attrs)}
      onSaved={onSaved}
    />
  );
}
