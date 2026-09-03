import type { SegmentComparator } from "@/services/segment.service";

export type FieldValueKind = "string" | "number" | "boolean" | "date" | "enum";

export interface SegmentFieldMeta {
  key: string;
  label: string;
  valueKind: FieldValueKind;
  comparators: SegmentComparator[];
  options?: { value: string; label: string }[];
}

/**
 * The canonical field list for the Segment rule builder - MUST exactly match
 * SegmentFieldRegistry.CONTACT_FIELDS/COMPANY_FIELDS in contact-service, since
 * the backend validates fields against a whitelist and rejects an unknown
 * field name with a 400 when saving a segment.
 */
export const CONTACT_FIELD_REGISTRY: SegmentFieldMeta[] = [
  {
    key: "status",
    label: "Status",
    valueKind: "enum",
    comparators: ["EQUALS", "NOT_EQUALS"],
    options: [
      { value: "ACTIVE", label: "Active" },
      { value: "ARCHIVED", label: "Archived" },
      { value: "MERGED", label: "Merged" },
      { value: "BLOCKED", label: "Blocked" },
    ],
  },
  {
    key: "type",
    label: "Type",
    valueKind: "enum",
    comparators: ["EQUALS", "NOT_EQUALS"],
    options: [
      { value: "GUEST", label: "Guest" },
      { value: "IDENTIFIED", label: "Identified" },
    ],
  },
  { key: "name", label: "Name", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  { key: "email", label: "Email", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  { key: "phone", label: "Phone", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  { key: "createdAt", label: "Signed up", valueKind: "date", comparators: ["GREATER_THAN", "LESS_THAN"] },
  { key: "lastActivityAt", label: "Last activity", valueKind: "date", comparators: ["GREATER_THAN", "LESS_THAN"] },
  {
    key: "emailSubscribed",
    label: "Email subscribed",
    valueKind: "boolean",
    comparators: ["EQUALS", "NOT_EQUALS"],
  },
];

export const COMPANY_FIELD_REGISTRY: SegmentFieldMeta[] = [
  { key: "name", label: "Name", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  { key: "website", label: "Website", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  { key: "industry", label: "Industry", valueKind: "string", comparators: ["EQUALS", "NOT_EQUALS", "CONTAINS"] },
  {
    key: "size",
    label: "Company size",
    valueKind: "number",
    comparators: ["EQUALS", "NOT_EQUALS", "GREATER_THAN", "LESS_THAN"],
  },
  { key: "createdAt", label: "Created at", valueKind: "date", comparators: ["GREATER_THAN", "LESS_THAN"] },
];

export const ATTRIBUTE_COMPARATORS: { value: SegmentComparator; label: string }[] = [
  { value: "EQUALS", label: "equals" },
  { value: "NOT_EQUALS", label: "not equals" },
  { value: "CONTAINS", label: "contains" },
  { value: "IS_SET", label: "is set" },
  { value: "IS_NOT_SET", label: "is not set" },
];

/** Chi hop le khi attribute co dataType NUMBER hoac DATE - can CAST dung kieu o backend
 * (SegmentQueryBuilder.buildAttributeRangeLeaf), khong ap dung cho STRING/BOOLEAN. */
export const ATTRIBUTE_RANGE_COMPARATORS: { value: SegmentComparator; label: string }[] = [
  { value: "GREATER_THAN", label: "greater than" },
  { value: "LESS_THAN", label: "less than" },
];

export const FIELD_COMPARATOR_LABELS: Record<string, string> = {
  EQUALS: "equals",
  NOT_EQUALS: "not equals",
  CONTAINS: "contains",
  GREATER_THAN: "after",
  LESS_THAN: "before",
};
