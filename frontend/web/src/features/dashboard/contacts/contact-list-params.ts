import type { ContactFilterParams, ContactStatus, ContactType } from "@/services/contact.service";
import type { BuiltinFilter } from "./builtin-filters";

export interface DayWindowParams {
  createdWithinDays?: number;
  activeWithinDays?: number;
}

/** List API parameters for a "window" sidebar filter; empty for every other kind. */
export function dayWindowParams(filter: BuiltinFilter | null | undefined): DayWindowParams {
  if (filter?.kind !== "window") return {};
  return filter.field === "createdAt"
    ? { createdWithinDays: filter.days }
    : { activeWithinDays: filter.days };
}

export interface ContactFilterBarValue {
  search: string;
  status: string;
  type: string;
  /** Empty means any tag (no tag filter). */
  tagIds: string[];
}

/** Filters shared by the list and the export, so both always show the same rows. */
export type ContactListFilterParams = ContactFilterParams;

/**
 * Combines the filter bar with the active sidebar filter (AND). A "type"
 * filter overrides the Type dropdown, which the page locks to that value.
 * Segments are handled by the caller: they replace the filter bar entirely.
 */
export function buildContactListParams(
  filters: ContactFilterBarValue,
  builtin: BuiltinFilter | null | undefined,
): ContactListFilterParams {
  const params: ContactListFilterParams = {
    status: filters.status !== "ANY" ? (filters.status as ContactStatus) : undefined,
    type: filters.type !== "ANY" ? (filters.type as ContactType) : undefined,
    q: filters.search.trim() || undefined,
    tagIds: filters.tagIds.length > 0 ? filters.tagIds : undefined,
    ...dayWindowParams(builtin),
  };
  if (builtin?.kind === "type") params.type = builtin.value;
  return params;
}
