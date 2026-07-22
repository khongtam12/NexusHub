export type TeammateStatus = "Active" | "Inactive" | "Invited";
export type TeammatesSeat = "FULL" | "LITE" | "-";
export type CopilotAccess = "Unlimited" | "Limited" | "None";
export type Permission = "Complete Access" | "Can view only" | "Custom";

export interface Teammate {
  id: string;
  name: string;
  email: string;
  avatarInitials: string;
  avatarColor: string;
  status: TeammateStatus;
  seat: TeammatesSeat;
  copilotAccess: CopilotAccess;
  permission: Permission;
  teams: string;
  twoFa: "Enabled" | "Disabled";
  alias: string;
  online: boolean;
}

export const TEAMMATES_TABS = [
  { id: "teammates", label: "Teammates" },
  { id: "invited",   label: "Invited" },
  { id: "roles",     label: "Roles" },
  { id: "scim",      label: "SCIM Provisioning" },
  { id: "logs",      label: "Activity logs" },
] as const;

export const INBOX_OPTIONS = [
  { id: "inbox-1", label: "Support" },
  { id: "inbox-2", label: "Sales" },
  { id: "inbox-3", label: "Engineering" },
  { id: "inbox-4", label: "Billing" },
] as const;

export const MOCK_TEAMMATES: Teammate[] = [
  {
    id: "1",
    name: "Tâm Không",
    email: "khongtam53@gmail.com",
    avatarInitials: "TK",
    avatarColor: "#3b5998",
    status: "Active",
    seat: "FULL",
    copilotAccess: "Unlimited",
    permission: "Complete Access",
    teams: "-",
    twoFa: "Disabled",
    alias: "-",
    online: true,
  },
];
