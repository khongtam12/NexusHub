import type { SegmentRule } from "@/services/segment.service";
import type { ContactType } from "@/services/contact.service";

/**
 * Fixed client-side filters (no real Segment is created in the DB) -
 * "type" reuses the existing list API (contactService.listContacts), "all"
 * is an unfiltered list, "rule" needs a condition-based query (e.g. a
 * lastActivityAt/createdAt time window) so it goes through
 * segmentService.previewRule (real Contact/Company fields only, nothing made up).
 *
 * Company has no real "activity" (last activity) field in the backend -
 * Company's "Active" temporarily uses createdAt within 7 days as a proxy
 * (same approach as "New" using a 30-day createdAt window), NOT the company's
 * actual activity.
 *
 * `hideable: false` marks a filter as always pinned, cannot be hidden (like
 * "All Users"/"All Leads" in Intercom) - every filter is hideable by default.
 */
export type BuiltinFilter = { key: string; label: string; hideable?: boolean } & (
  | { kind: "type"; value: ContactType }
  | { kind: "rule"; rule: SegmentRule }
  | { kind: "all" }
);

export const PEOPLE_BUILTIN_FILTERS: BuiltinFilter[] = [
  { key: "all-users", label: "All users", kind: "type", value: "IDENTIFIED", hideable: false },
  { key: "all-leads", label: "All leads", kind: "type", value: "GUEST", hideable: false },
  {
    key: "active",
    label: "Recently active",
    kind: "rule",
    rule: {
      operator: "AND",
      conditions: [{ type: "FIELD", field: "lastActivityAt", comparator: "GREATER_THAN", value: "NOW-7d" }],
    },
  },
  {
    key: "new",
    label: "New",
    kind: "rule",
    rule: {
      operator: "AND",
      conditions: [{ type: "FIELD", field: "createdAt", comparator: "GREATER_THAN", value: "NOW-7d" }],
    },
  },
];

export const COMPANY_BUILTIN_FILTERS: BuiltinFilter[] = [
  { key: "all-companies", label: "All companies", kind: "all", hideable: false },
  {
    key: "active",
    label: "Recently active",
    kind: "rule",
    rule: {
      operator: "AND",
      conditions: [{ type: "FIELD", field: "createdAt", comparator: "GREATER_THAN", value: "NOW-7d" }],
    },
  },
  {
    key: "new",
    label: "New",
    kind: "rule",
    rule: {
      operator: "AND",
      conditions: [{ type: "FIELD", field: "createdAt", comparator: "GREATER_THAN", value: "NOW-30d" }],
    },
  },
];
