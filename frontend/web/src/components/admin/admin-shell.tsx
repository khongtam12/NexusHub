"use client";

import { useEffect, useState, type ComponentType, type ReactNode } from "react";
import Link from "next/link";
import { usePathname, useRouter } from "next/navigation";
import { Dropdown, Tooltip } from "antd";
import {
  Activity,
  ArrowLeft,
  Building2,
  ChevronDown,
  Cpu,
  FileClock,
  HeartPulse,
  KeyRound,
  Layers,
  LayoutDashboard,
  LogOut,
  Megaphone,
  PanelLeftClose,
  PanelLeftOpen,
  Users,
} from "lucide-react";
import { ChangePasswordModal } from "@/components/admin/change-password-modal";
import { NexusHubMark } from "@/components/shell/marketing-shell";
import { authService } from "@/services/auth.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { useAuthStore } from "@/stores/auth-store";

const SIDEBAR_STORAGE_KEY = "nh_admin_sidebar_collapsed";

interface NavItem {
  key: string;
  href: string;
  label: string;
  icon: ComponentType<{ className?: string }>;
  superAdminOnly?: boolean;
}

interface NavGroup {
  title: string;
  items: NavItem[];
}

const NAV_GROUPS: NavGroup[] = [
  {
    title: "Quản lý",
    items: [
      { key: "home", href: "/admin", label: "Tổng quan", icon: LayoutDashboard },
      { key: "users", href: "/admin/users", label: "Người dùng", icon: Users },
      { key: "tenants", href: "/admin/tenants", label: "Tenant", icon: Building2 },
      { key: "plans", href: "/admin/plans", label: "Gói dịch vụ", icon: Layers },
    ],
  },
  {
    title: "Vận hành",
    items: [
      { key: "diagnostics", href: "/admin/diagnostics", label: "Chẩn đoán kênh", icon: Activity },
      { key: "ai-ops", href: "/admin/ai-ops", label: "Vận hành AI", icon: Cpu },
      {
        key: "system-health",
        href: "/admin/system-health",
        label: "Sức khoẻ hệ thống",
        icon: HeartPulse,
      },
    ],
  },
  {
    title: "Hệ thống",
    items: [
      {
        key: "announcements",
        href: "/admin/announcements",
        label: "Thông báo hệ thống",
        icon: Megaphone,
      },
      {
        key: "audit",
        href: "/admin/audit-logs",
        label: "Nhật ký quản trị",
        icon: FileClock,
        superAdminOnly: true,
      },
    ],
  },
];

export function AdminShell({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { isSuperAdmin } = useAdminRole();
  const visibleGroups = NAV_GROUPS.map((group) => ({
    ...group,
    items: group.items.filter((item) => !item.superAdminOnly || isSuperAdmin),
  })).filter((group) => group.items.length > 0);
  const user = useAuthStore((state) => state.user);
  const [collapsed, setCollapsed] = useState(false);
  const [passwordOpen, setPasswordOpen] = useState(false);

  useEffect(() => {
    const timer = window.setTimeout(() => {
      try {
        setCollapsed(localStorage.getItem(SIDEBAR_STORAGE_KEY) === "true");
      } catch {
        // Ignore storage errors
      }
    }, 0);
    return () => window.clearTimeout(timer);
  }, []);

  const toggleCollapsed = () => {
    setCollapsed((prev) => {
      const next = !prev;
      try {
        localStorage.setItem(SIDEBAR_STORAGE_KEY, String(next));
      } catch {
        // Ignore storage errors
      }
      return next;
    });
  };

  const selectedKey = pathname?.startsWith("/admin/users")
    ? "users"
    : pathname?.startsWith("/admin/tenants")
      ? "tenants"
      : pathname?.startsWith("/admin/plans")
        ? "plans"
        : pathname?.startsWith("/admin/diagnostics")
          ? "diagnostics"
          : pathname?.startsWith("/admin/ai-ops")
            ? "ai-ops"
            : pathname?.startsWith("/admin/system-health")
              ? "system-health"
              : pathname?.startsWith("/admin/announcements")
                ? "announcements"
                : pathname?.startsWith("/admin/audit-logs")
                  ? "audit"
                  : "home";

  const backRoute = /^\/admin\/users\/[^/]+/.test(pathname ?? "")
    ? { href: "/admin/users", label: "Người dùng", current: "Chi tiết tài khoản" }
    : /^\/admin\/tenants\/[^/]+/.test(pathname ?? "")
      ? { href: "/admin/tenants", label: "Tenant", current: "Chi tiết workspace" }
      : null;

  const handleLogout = async () => {
    await authService.logout();
    router.replace("/admin/login");
  };

  return (
    <div className="admin-portal flex min-h-screen bg-[#090a0d] text-[#F5F6F8] antialiased">
      {/* Monochrome Sidebar */}
      <aside
        className={`sticky top-0 flex h-screen shrink-0 flex-col border-r border-white/[0.07] bg-[#0c0e13] transition-[width] duration-200 ${
          collapsed ? "w-[68px]" : "w-[232px]"
        }`}
      >
        {/* Brand Header */}
        <div
          className={`flex h-14 shrink-0 items-center border-b border-white/[0.06] ${
            collapsed ? "justify-center px-2" : "justify-between px-4"
          }`}
        >
          <Link
            href="/admin"
            className="flex items-center gap-2.5 overflow-hidden text-sm font-semibold tracking-tight text-[#F5F6F8]"
          >
            <NexusHubMark className="h-7 w-7 shrink-0 border border-white/15" />
            {!collapsed && <span className="truncate">NexusHub Admin</span>}
          </Link>

          {!collapsed && (
            <button
              type="button"
              onClick={toggleCollapsed}
              title="Thu gọn thanh điều hướng"
              className="rounded-md p-1.5 text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0] cursor-pointer"
            >
              <PanelLeftClose className="h-4 w-4" />
            </button>
          )}
        </div>

        {/* Navigation Groups */}
        <nav className="flex-1 overflow-y-auto px-2.5 py-3">
          <div className="flex flex-col gap-4">
            {visibleGroups.map((group) => (
              <div key={group.title} className="flex flex-col gap-1">
                {!collapsed && (
                  <div className="px-2.5 pb-1 text-[10px] font-semibold uppercase tracking-wider text-[#5A6270]">
                    {group.title}
                  </div>
                )}

                {group.items.map((item) => {
                  const Icon = item.icon;
                  const active = selectedKey === item.key;
                  const linkEl = (
                    <Link
                      key={item.key}
                      href={item.href}
                      aria-current={active ? "page" : undefined}
                      className={`flex items-center rounded-lg text-[13.5px] font-medium transition ${
                        collapsed ? "h-10 justify-center px-0" : "gap-2.5 px-2.5 py-2"
                      } ${
                        active
                          ? "border border-white/[0.09] bg-white/[0.08] text-[#F5F6F8]"
                          : "border border-transparent text-[#8F98A8] hover:bg-white/[0.04] hover:text-[#E5E7EB]"
                      }`}
                    >
                      <Icon
                        className={`h-4 w-4 shrink-0 ${
                          active ? "text-[#F5F6F8]" : "text-[#6B7280]"
                        }`}
                      />
                      {!collapsed && <span className="truncate">{item.label}</span>}
                    </Link>
                  );

                  return collapsed ? (
                    <Tooltip key={item.key} title={item.label} placement="right">
                      {linkEl}
                    </Tooltip>
                  ) : (
                    linkEl
                  );
                })}
              </div>
            ))}
          </div>
        </nav>

        {/* Bottom Expand Button when collapsed */}
        {collapsed && (
          <div className="flex shrink-0 justify-center border-t border-white/[0.06] p-2.5">
            <Tooltip title="Mở rộng thanh điều hướng" placement="right">
              <button
                type="button"
                onClick={toggleCollapsed}
                className="flex h-9 w-9 items-center justify-center rounded-lg text-[#6B7280] transition hover:bg-white/[0.06] hover:text-[#D1D7E0] cursor-pointer"
              >
                <PanelLeftOpen className="h-4 w-4" />
              </button>
            </Tooltip>
          </div>
        )}
      </aside>

      {/* Right Main Area */}
      <div className="flex min-w-0 flex-1 flex-col">
        <header className="sticky top-0 z-20 flex h-14 shrink-0 items-center justify-between gap-3 border-b border-white/[0.07] bg-[#0c0e13]/95 px-6 backdrop-blur">
          <div className="flex min-w-0 items-center gap-2">
            {backRoute && (
              <>
                <Link
                  href={backRoute.href}
                  className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-white/[0.1] bg-white/[0.02] px-2.5 text-xs font-medium text-[#D1D7E0] transition hover:border-white/[0.18] hover:bg-white/[0.06] hover:text-white"
                >
                  <ArrowLeft className="h-3.5 w-3.5" />
                  <span>{backRoute.label}</span>
                </Link>
                <span className="text-xs text-[#4B5563]">/</span>
                <span className="truncate text-xs text-[#9BA3B2]">{backRoute.current}</span>
              </>
            )}
          </div>

          <div className="flex shrink-0 items-center gap-3">
            <span
              className={`inline-flex items-center rounded-md border px-2 py-0.5 text-[11px] font-medium ${
                isSuperAdmin
                  ? "border-amber-400/30 bg-amber-500/10 text-amber-300"
                  : "border-sky-400/30 bg-sky-500/10 text-sky-300"
              }`}
            >
              {isSuperAdmin ? "Quản trị cấp cao" : "Hỗ trợ vận hành"}
            </span>

            <Dropdown
              placement="bottomRight"
              menu={{
                items: [
                  ...(user?.googleLinked
                    ? []
                    : [
                        {
                          key: "change-password",
                          icon: <KeyRound className="h-3.5 w-3.5" />,
                          label: "Đổi mật khẩu",
                          onClick: () => setPasswordOpen(true),
                        },
                      ]),
                  {
                    key: "logout",
                    icon: <LogOut className="h-3.5 w-3.5" />,
                    label: "Đăng xuất",
                    danger: true,
                    onClick: () => void handleLogout(),
                  },
                ],
              }}
            >
              <button
                type="button"
                className="inline-flex h-8 items-center gap-1.5 rounded-lg border border-transparent px-2.5 text-xs font-medium text-[#D1D7E0] transition hover:border-white/[0.08] hover:bg-white/[0.05] hover:text-white cursor-pointer"
              >
                <span className="max-w-[200px] truncate">{user?.email || "Tài khoản admin"}</span>
                <ChevronDown className="h-3.5 w-3.5 text-[#6B7280]" />
              </button>
            </Dropdown>
          </div>
        </header>

        <main className="min-w-0 flex-1 p-6">{children}</main>

        {passwordOpen && <ChangePasswordModal onClose={() => setPasswordOpen(false)} />}
      </div>
    </div>
  );
}
