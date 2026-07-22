import type { ReactNode } from "react";
import { SettingsLayout } from "@/features/dashboard/settings/settings-layout";

export default function DashboardSettingsLayout({
  children,
}: {
  children: ReactNode;
}) {
  return <SettingsLayout>{children}</SettingsLayout>;
}
