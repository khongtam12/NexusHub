import type { ComponentType } from "react";
import {
  AppstoreOutlined,
  BarChartOutlined,
  BookOutlined,
  HomeOutlined,
  InboxOutlined,
  SendOutlined,
  SettingOutlined,
  TeamOutlined,
  UserOutlined,
} from "@ant-design/icons";

export type IconName =
  | "home"
  | "inbox"
  | "grid"
  | "book"
  | "chart"
  | "send"
  | "users"
  | "gear"
  | "user";

const ICON_MAP: Record<IconName, ComponentType<{ className?: string }>> = {
  home: HomeOutlined,
  inbox: InboxOutlined,
  grid: AppstoreOutlined,
  book: BookOutlined,
  chart: BarChartOutlined,
  send: SendOutlined,
  users: TeamOutlined,
  gear: SettingOutlined,
  user: UserOutlined,
};

export function DashboardIcon({
  name,
  className = "text-[17px] leading-none",
}: {
  name: IconName;
  className?: string;
}) {
  const Icon = ICON_MAP[name];
  return <Icon className={className} aria-hidden="true" />;
}
