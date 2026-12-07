import type { ContactType } from "@/services/contact.service";

/**
 * Fixed sidebar filters (no real Segment is created in the DB). Every People
 * filter maps onto the regular contact list API, so the search/status/type/tag
 * bar keeps working on top of it:
 *  - "type" pins the contact type (the Type dropdown is locked to it);
 *  - "window" keeps rows whose createdAt/lastActivityAt falls within the last
 *    N days, resolved by the backend against its own clock (createdWithinDays /
 *    activeWithinDays) so it matches the segment engine's NOW-Nd;
 *  - "all" adds nothing.
 * Company filters work the same way on the company list API (search + window).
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
  | { kind: "window"; field: "createdAt" | "lastActivityAt"; days: number }
  | { kind: "all" }
);

export const PEOPLE_BUILTIN_FILTERS: BuiltinFilter[] = [
  { key: "all-users", label: "All users", kind: "type", value: "IDENTIFIED", hideable: false },
  { key: "all-leads", label: "All leads", kind: "type", value: "GUEST", hideable: false },
  {
    key: "active",
    label: "Recently active",
    kind: "window",
    field: "lastActivityAt",
    days: 7,
  },
  {
    key: "new",
    label: "New",
    kind: "window",
    field: "createdAt",
    days: 7,
  },
];

export const COMPANY_BUILTIN_FILTERS: BuiltinFilter[] = [
  { key: "all-companies", label: "All companies", kind: "all", hideable: false },
  { key: "active", label: "Recently active", kind: "window", field: "createdAt", days: 7 },
  { key: "new", label: "New", kind: "window", field: "createdAt", days: 30 },
];
