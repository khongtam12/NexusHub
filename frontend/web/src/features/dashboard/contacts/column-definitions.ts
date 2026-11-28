import type { ColumnOption } from "@/components/crm/column-picker";

/**
 * Fixed fields that always exist on ContactResponse/CompanyResponse - as
 * opposed to a custom attribute (dynamic, per-tenant). Only lists fields that
 * make sense to show as a table column - excludes avatarUrl (already shown as
 * the avatar next to Name), id/tenantId (internal identifiers), notes
 * (free-text list, viewed in the detail panel).
 */
export const CONTACT_BASE_COLUMNS: ColumnOption[] = [
  { key: "email", label: "Email" },
  { key: "phone", label: "Phone" },
  { key: "company", label: "Company" },
  { key: "type", label: "Type" },
  { key: "status", label: "Status" },
  { key: "tags", label: "Tags" },
  { key: "channels", label: "Channels" },
  { key: "emailSubscribed", label: "Email subscribed" },
  { key: "lastActivityAt", label: "Last seen" },
  { key: "createdAt", label: "Created" },
];

/**
 * Same idea as CONTACT_BASE_COLUMNS - only real fields that make sense on
 * Company. Intercom-style attributes like "Company web sessions"/"Plan"/
 * "Monthly spend"/"Company segment" do NOT exist in this domain (this isn't
 * CRM billing/analytics) so no column is made up for them. "industry"/"size"
 * are real fields on the Company entity (entered manually via the form), as
 * opposed to a custom attribute (dynamic, tenant-defined).
 */
export const COMPANY_BASE_COLUMNS: ColumnOption[] = [
  { key: "website", label: "Website" },
  { key: "industry", label: "Company industry" },
  { key: "size", label: "Company size" },
  { key: "createdAt", label: "Created" },
  { key: "tags", label: "Tags" },
  { key: "contactCount", label: "People" },
];

/**
 * Only the columns that already existed are visible by default (requirement:
 * "the default should remain the current information") - a new column added to
 * CONTACT_BASE_COLUMNS/COMPANY_BASE_COLUMNS must be opted into via ColumnPicker,
 * it doesn't show automatically.
 */
export const DEFAULT_CONTACT_VISIBLE_COLUMNS = ["email", "phone", "company", "type", "status", "lastActivityAt"];
export const DEFAULT_COMPANY_VISIBLE_COLUMNS = ["website", "industry", "contactCount", "createdAt"];
