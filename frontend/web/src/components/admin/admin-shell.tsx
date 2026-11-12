"use client";

import { useState, type ReactNode } from "react";
import { useRouter, usePathname } from "next/navigation";
import { Layout, Menu, Button, Tag, Dropdown } from "antd";
import {
  UserOutlined,
  ApartmentOutlined,
  FileSearchOutlined,
  LogoutOutlined,
  DashboardOutlined,
  ExperimentOutlined,
  KeyOutlined,
  ApiOutlined,
  ThunderboltOutlined,
  HeartOutlined,
  NotificationOutlined,
} from "@ant-design/icons";
import { ChangePasswordModal } from "@/components/admin/change-password-modal";
import { authService } from "@/services/auth.service";
import { useAdminRole } from "@/hooks/use-admin-role";
import { useAuthStore } from "@/stores/auth-store";

const { Sider, Header, Content } = Layout;

export function AdminShell({ children }: { children: ReactNode }) {
  const router = useRouter();
  const pathname = usePathname();
  const { systemRole, isSuperAdmin } = useAdminRole();
  const user = useAuthStore((state) => state.user);
  const [collapsed, setCollapsed] = useState(false);
  const [passwordOpen, setPasswordOpen] = useState(false);

  const selectedKey = pathname?.startsWith("/admin/users")
    ? "users"
    : pathname?.startsWith("/admin/tenants")
      ? "tenants"
      : pathname?.startsWith("/admin/diagnostics")
        ? "diagnostics"
        : pathname?.startsWith("/admin/ai-ops")
          ? "ai-ops"
          : pathname?.startsWith("/admin/ai-evaluation")
            ? "ai-evaluation"
            : pathname?.startsWith("/admin/system-health")
              ? "system-health"
              : pathname?.startsWith("/admin/announcements")
                ? "announcements"
                : pathname?.startsWith("/admin/audit-logs")
                  ? "audit"
                  : "home";

  const handleLogout = async () => {
    await authService.logout();
    router.replace("/admin/login");
  };

  return (
    <Layout className="min-h-screen">
      <Sider
        collapsible
        collapsed={collapsed}
        onCollapse={setCollapsed}
        theme="dark"
        width={220}
      >
        <div className="flex h-14 items-center justify-center px-3 text-base font-semibold text-white">
          {collapsed ? "NH" : "NexusHub Admin"}
        </div>
        <Menu
          theme="dark"
          mode="inline"
          selectedKeys={[selectedKey]}
          items={[
            {
              key: "home",
              icon: <DashboardOutlined />,
              label: "Tổng quan",
              onClick: () => router.push("/admin"),
            },
            {
              key: "users",
              icon: <UserOutlined />,
              label: "Người dùng",
              onClick: () => router.push("/admin/users"),
            },
            {
              key: "tenants",
              icon: <ApartmentOutlined />,
              label: "Tenant",
              onClick: () => router.push("/admin/tenants"),
            },
            {
              key: "diagnostics",
              icon: <ApiOutlined />,
              label: "Chẩn đoán kênh",
              onClick: () => router.push("/admin/diagnostics"),
            },
            {
              key: "ai-ops",
              icon: <ThunderboltOutlined />,
              label: "AI Operations",
              onClick: () => router.push("/admin/ai-ops"),
            },
            {
              key: "ai-evaluation",
              icon: <ExperimentOutlined />,
              label: "AI Evaluation",
              onClick: () => router.push("/admin/ai-evaluation"),
            },
            {
              key: "system-health",
              icon: <HeartOutlined />,
              label: "Sức khỏe Hệ thống",
              onClick: () => router.push("/admin/system-health"),
            },
            {
              key: "announcements",
              icon: <NotificationOutlined />,
              label: "Thông báo Hệ thống",
              onClick: () => router.push("/admin/announcements"),
            },
            {
              key: "audit",
              icon: <FileSearchOutlined />,
              label: "Nhật ký quản trị",
              onClick: () => router.push("/admin/audit-logs"),
            },
          ]}
        />
      </Sider>
      <Layout>
        <Header className="flex items-center justify-end gap-3 bg-[#0e0f15] px-4">
          <Tag color={isSuperAdmin ? "gold" : "blue"}>{systemRole}</Tag>
          <Dropdown
            menu={{
              items: [
                ...(user?.googleLinked
                  ? []
                  : [
                      {
                        key: "change-password",
                        icon: <KeyOutlined />,
                        label: "Change password",
                        onClick: () => setPasswordOpen(true),
                      },
                    ]),
                {
                  key: "logout",
                  icon: <LogoutOutlined />,
                  label: "Đăng xuất",
                  onClick: handleLogout,
                },
              ],
            }}
          >
            <Button type="text" className="!text-white">
              {user?.email || "Tài khoản admin"}
            </Button>
          </Dropdown>
        </Header>
        <Content className="min-h-[calc(100vh-56px)] bg-[#090a0d] p-6 text-white">
          {children}
        </Content>
        {passwordOpen && <ChangePasswordModal onClose={() => setPasswordOpen(false)} />}
      </Layout>
    </Layout>
  );
}
