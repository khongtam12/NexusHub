"use client";

import { EntityTagsTab } from "@/components/crm/entity-tags-tab";
import { companyService } from "@/services/company.service";

interface CompanyTagsTabProps {
  companyId: string;
  onChanged: () => void;
}

export function CompanyTagsTab({ companyId, onChanged }: CompanyTagsTabProps) {
  return (
    <EntityTagsTab
      entityType="COMPANY"
      entityId={companyId}
      listAssignedTags={(id) => companyService.listCompanyTags(id)}
      assignTag={(id, tagId, createdBy) => companyService.assignTag(id, tagId, createdBy)}
      unassignTag={(id, tagId) => companyService.unassignTag(id, tagId)}
      onChanged={onChanged}
    />
  );
}
