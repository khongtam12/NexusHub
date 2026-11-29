import { PERMISSIONS, type PermissionKey } from "@/constants/permission-keys";

/**
 * Danh sách tab của trang Settings và quyền cần để mở từng tab.
 * Dùng chung cho sidebar settings, guard cấp tab và route rule của /dashboard/settings.
 * Đây chỉ để ẩn UI; quyền thật do backend/gateway kiểm tra.
 */

export interface SettingsNavItem {
  id: string;
  name: string;
  tabKey: string;
  icon?: string;
  /** Chưa có trang cấu hình, hiển thị badge "Coming soon". */
  comingSoon?: boolean;
}

export interface SettingsNavGroup {
  name: string;
  items?: SettingsNavItem[];
  /** Cả nhóm chưa có tính năng, hiển thị badge "Coming soon". */
  comingSoon?: boolean;
}

export const DEFAULT_SETTINGS_TAB = "general";

/** Tab không khai báo ở đây thì cần quyền mặc định (giữ nguyên hành vi cũ của trang Settings). */
const DEFAULT_TAB_PERMISSIONS: PermissionKey[] = [PERMISSIONS.settings.general];

/**
 * Tab mở cho người không phải admin. Chỉ cần MỘT trong các quyền.
 * Macros: agent tự quản lý macro cá nhân; người quản lý macro dùng chung cũng vào được.
 */
const TAB_PERMISSIONS: Record<string, PermissionKey[]> = {
  // Workspace
  general: [PERMISSIONS.settings.general],
  teammates: [PERMISSIONS.settings.teammates],
  owners: [PERMISSIONS.settings.teammates],
  hours: [PERMISSIONS.settings.teams],
  brands: [PERMISSIONS.settings.general],
  security: [PERMISSIONS.settings.general],
  // Subscription
  subscription: [PERMISSIONS.settings.billing],
  // Channels
  "web-widget": [PERMISSIONS.settings.messenger],
  email: [PERMISSIONS.settings.messenger],
  whatsapp: [PERMISSIONS.settings.messenger],
  facebook: [PERMISSIONS.settings.messenger],
  instagram: [PERMISSIONS.settings.messenger],
  telegram: [PERMISSIONS.settings.messenger],
  viber: [PERMISSIONS.settings.messenger],
  tiktok: [PERMISSIONS.settings.messenger],
  line: [PERMISSIONS.settings.messenger],
  wechat: [PERMISSIONS.settings.messenger],
  // Inbox
  "team-inbox": [PERMISSIONS.settings.teams],
  assignments: [PERMISSIONS.inbox.workloadManage, PERMISSIONS.settings.teams],
  macros: [PERMISSIONS.inbox.personalMacros, PERMISSIONS.inbox.manageSharedMacros],
  "email-rules": [PERMISSIONS.inbox.manageRules],
  tickets: [PERMISSIONS.inbox.manageTicketsSlas],
  slas: [PERMISSIONS.inbox.manageTicketsSlas],
  // Integrations
  integrations: [PERMISSIONS.automation.manageAgent, PERMISSIONS.automation.viewSettings],
  // Data
  tags: [PERMISSIONS.data.tags],
  attributes: [PERMISSIONS.data.profiles, PERMISSIONS.data.workspace],
};

export function permissionsForSettingsTab(tab: string): PermissionKey[] {
  return TAB_PERMISSIONS[tab] ?? DEFAULT_TAB_PERMISSIONS;
}

/** Quyền đủ để vào /dashboard/settings: có quyền của ít nhất một tab. */
export const SETTINGS_ROUTE_PERMISSIONS: PermissionKey[] = Array.from(
  new Set([...DEFAULT_TAB_PERMISSIONS, ...Object.values(TAB_PERMISSIONS).flat()]),
);

export const SETTINGS_NAV_GROUPS: SettingsNavGroup[] = [
  {
    name: "Workspace",
    items: [
      { id: "general", name: "General", tabKey: "general", icon: "general" },
      { id: "teammates", name: "Teammates", tabKey: "teammates", icon: "teammates" },
      { id: "owners", name: "Workspace owners", tabKey: "owners", icon: "owners" },
      { id: "brands", name: "Brands", tabKey: "brands", icon: "brands" },
      { id: "security", name: "Security", tabKey: "security", icon: "security" },
      { id: "multilingual", name: "Multilingual", tabKey: "multilingual", icon: "multilingual", comingSoon: true },
    ],
  },
  {
    name: "Subscription",
    items: [
      { id: "subscription", name: "Plans & billing", tabKey: "subscription", icon: "subscription" },
    ],
  },
  {
    name: "Channels",
    items: [
      { id: "web-widget", name: "Web Widget", tabKey: "web-widget" },
      { id: "email", name: "Email", tabKey: "email" },
      { id: "whatsapp", name: "WhatsApp", tabKey: "whatsapp", comingSoon: true },
      { id: "facebook", name: "Facebook", tabKey: "facebook" },
      { id: "instagram", name: "Instagram", tabKey: "instagram" },
      { id: "telegram", name: "Telegram", tabKey: "telegram" },
      { id: "zalo-bot", name: "Zalo Bot", tabKey: "zalo-bot" },
      { id: "viber", name: "Viber", tabKey: "viber", comingSoon: true },
      { id: "tiktok", name: "TikTok", tabKey: "tiktok", comingSoon: true },
      { id: "line", name: "Line", tabKey: "line", comingSoon: true },
      { id: "wechat", name: "WeChat", tabKey: "wechat", comingSoon: true },
    ],
  },
  {
    name: "Inbox",
    items: [
      { id: "team-inbox", name: "Team Inboxes", tabKey: "team-inbox" },
      { id: "hours", name: "Office hours", tabKey: "hours" },
      { id: "assignments", name: "Assignments", tabKey: "assignments" },
      { id: "macros", name: "Macros", tabKey: "macros" },
      { id: "email-rules", name: "Email Rules", tabKey: "email-rules" },
      { id: "tickets", name: "Tickets", tabKey: "tickets" },
      { id: "slas", name: "SLAs", tabKey: "slas" },
    ],
  },
  { name: "AI & Automation", comingSoon: true },
  {
    name: "Integrations",
    items: [
      { id: "integrations", name: "API & MCP Tools", tabKey: "integrations" },
    ],
  },
  {
    name: "Data",
    items: [
      { id: "tags", name: "Tags", tabKey: "tags" },
      { id: "attributes", name: "Attributes", tabKey: "attributes" },
    ],
  },
];

type CanAny = (permissions: string[]) => boolean;

export function canAccessSettingsTab(tab: string, canAny: CanAny): boolean {
  return canAny(permissionsForSettingsTab(tab));
}

/**
 * Lọc sidebar theo quyền. Nhóm "Coming soon" không có tab con được coi như tab mặc định
 * (chỉ người quản trị workspace mới thấy).
 */
export function visibleSettingsNav(canAny: CanAny): SettingsNavGroup[] {
  return SETTINGS_NAV_GROUPS.flatMap((group) => {
    if (group.comingSoon) return [];
    if (!group.items) {
      return canAny(DEFAULT_TAB_PERMISSIONS) ? [group] : [];
    }
    const items = group.items.filter(
      (item) => !item.comingSoon && canAccessSettingsTab(item.tabKey, canAny),
    );
    return items.length ? [{ ...group, items }] : [];
  });
}

/** Tab đầu tiên (theo thứ tự sidebar) người dùng mở được, bỏ qua tab "Coming soon". */
export function firstAccessibleSettingsTab(canAny: CanAny): string | null {
  for (const group of SETTINGS_NAV_GROUPS) {
    for (const item of group.items ?? []) {
      if (!item.comingSoon && canAccessSettingsTab(item.tabKey, canAny)) {
        return item.tabKey;
      }
    }
  }
  return null;
}
