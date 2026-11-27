export type TeammateStatus = "Active" | "Suspended" | "Inactive" | "Invited";
export type TeammatesSeat = "FULL" | "LITE" | "-";
export type CopilotAccess = "Unlimited" | "Included" | "Off";
export type Permission = "Complete Access" | "Limited Access" | "Custom";

export const TEAMMATES_TABS = [
  { id: "teammates", label: "Teammates" },
  { id: "invited", label: "Invited" },
  { id: "roles", label: "Roles" },
] as const;
