import type { SegmentRule } from "@/services/segment.service";
import type { ContactType } from "@/services/contact.service";

/**
 * Filter dung san co dinh phia client (khong tao Segment that trong DB) -
 * "type" tai dung lai API list hien co (contactService.listContacts), "all"
 * la list khong loc gi ca, "rule" can query theo dieu kien (vd: khoang thoi
 * gian lastActivityAt/createdAt) nen phai di qua segmentService.previewRule
 * (chi Contact/Company field that, khong bia du lieu).
 *
 * Company khong co truong "hoat dong" (last activity) that trong backend -
 * "Active" cua Company dung tam createdAt trong 7 ngay lam proxy (giong cach
 * "New" dung createdAt 30 ngay), KHONG phai hoat dong that cua company do.
 *
 * `hideable: false` danh dau filter luon pinned, khong cho an (giong
 * "All Users"/"All Leads" trong Intercom) - mac dinh moi filter deu hideable.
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
    label: "Active",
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
    label: "Active",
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
