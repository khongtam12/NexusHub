export const primaryNav = [
  { label: "Home", href: "/dashboard", icon: "home" },
  { label: "Inbox", href: "/dashboard/inbox", icon: "inbox" },
  { label: "Fin AI Agent", href: "/dashboard/ai-agent", icon: "grid" },
  { label: "Knowledge", href: "/dashboard/knowledge", icon: "book" },
  { label: "Reports", href: "/dashboard/reports", icon: "chart" },
  { label: "Outbound", href: "/dashboard/outbound", icon: "send" },
  { label: "Contacts", href: "/dashboard/contacts", icon: "users" },
] as const;

export const secondaryNav = [
  { label: "Settings", href: "/dashboard/settings", icon: "gear" },
  { label: "Profile", href: "/dashboard/profile", icon: "user" },
] as const;

export type NavItem = (typeof primaryNav)[number] | (typeof secondaryNav)[number];
