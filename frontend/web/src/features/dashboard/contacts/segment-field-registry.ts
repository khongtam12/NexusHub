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
 * Danh sach field chuan cho Segment rule builder - PHAI khop dung
 * SegmentFieldRegistry.CONTACT_FIELDS/COMPANY_FIELDS ben contact-service
 * (Giai doan 3), vi backend validate field bang whitelist, gui sai ten se
 * bi tu choi 400 luc luu segment.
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
  { key: "createdAt", label: "Created at", valueKind: "date", comparators: ["GREATER_THAN", "LESS_THAN"] },
];

export const ATTRIBUTE_COMPARATORS: { value: SegmentComparator; label: string }[] = [
  { value: "EQUALS", label: "bằng" },
  { value: "NOT_EQUALS", label: "khác" },
  { value: "CONTAINS", label: "chứa" },
  { value: "IS_SET", label: "đã có giá trị" },
  { value: "IS_NOT_SET", label: "chưa có giá trị" },
];

export const FIELD_COMPARATOR_LABELS: Record<string, string> = {
  EQUALS: "bằng",
  NOT_EQUALS: "khác",
  CONTAINS: "chứa",
  GREATER_THAN: "sau",
  LESS_THAN: "trước",
};
