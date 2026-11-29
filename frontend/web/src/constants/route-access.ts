import { PERMISSIONS, type PermissionKey } from "@/constants/permission-keys";
import { SETTINGS_ROUTE_PERMISSIONS } from "@/features/dashboard/settings/settings-nav";

/**
 * Bảng khai báo route -> quyền yêu cầu (nguồn duy nhất cho FE).
 * Key phải khớp PermissionRegistry ở membership-service.
 * Quy tắc khớp: prefix dài nhất thắng; route không có rule = ai cũng vào được.
 * Lưu ý: đây chỉ để ẩn UI; bảo mật thật nằm ở backend/gateway.
 */
export interface RouteRule {
  prefix: string;
  /** Chỉ cần có MỘT trong các quyền này là được vào. */
  anyOf: PermissionKey[];
}

export const ROUTE_RULES: RouteRule[] = [
  { prefix: "/dashboard/settings/teammates", anyOf: [PERMISSIONS.settings.teammates] },
  { prefix: "/dashboard/settings/billing", anyOf: [PERMISSIONS.settings.billing] },
  // Vào được trang Settings nếu mở được ít nhất một tab; từng tab được chặn tiếp bởi SettingsTabGuard.
  { prefix: "/dashboard/settings", anyOf: SETTINGS_ROUTE_PERMISSIONS },
  { prefix: "/dashboard/ai-agent", anyOf: [PERMISSIONS.automation.viewSettings] },
  { prefix: "/dashboard/knowledge/analytics", anyOf: [PERMISSIONS.knowledge.viewAnalytics] },
  { prefix: "/dashboard/knowledge/help-center", anyOf: [PERMISSIONS.knowledge.publish] },
  { prefix: "/dashboard/knowledge/gap-suggestions", anyOf: [PERMISSIONS.knowledge.manageContent] },
  { prefix: "/dashboard/knowledge/github/callback", anyOf: [PERMISSIONS.knowledge.manageSources] },
  {
    prefix: "/dashboard/knowledge",
    anyOf: [
      PERMISSIONS.knowledge.manageContent,
      PERMISSIONS.knowledge.draft,
      PERMISSIONS.knowledge.publish,
      PERMISSIONS.knowledge.manageFolders,
      PERMISSIONS.knowledge.manageSources,
      PERMISSIONS.knowledge.viewAnalytics,
    ],
  },
  { prefix: "/dashboard/reports", anyOf: [PERMISSIONS.reports.access] },
  {
    prefix: "/dashboard/outbound",
    anyOf: [
      PERMISSIONS.outbound.bulkMessage,
      PERMISSIONS.outbound.sendEmails,
      PERMISSIONS.outbound.exportData,
    ],
  },
  { prefix: "/dashboard/contacts", anyOf: [PERMISSIONS.data.accessLists] },
  { prefix: "/dashboard/companies", anyOf: [PERMISSIONS.data.accessLists] },
  {
    prefix: "/dashboard/inbox",
    anyOf: [
      PERMISSIONS.inbox.viewAssigned,
      PERMISSIONS.inbox.viewMentions,
      PERMISSIONS.inbox.viewAll,
      PERMISSIONS.inbox.viewTeams,
      PERMISSIONS.inbox.viewQueue,
      PERMISSIONS.inbox.viewManagement,
    ],
  },
];

export function findRouteRule(pathname: string): RouteRule | undefined {
  return ROUTE_RULES.filter(
    (rule) => pathname === rule.prefix || pathname.startsWith(`${rule.prefix}/`),
  ).sort((a, b) => b.prefix.length - a.prefix.length)[0];
}

