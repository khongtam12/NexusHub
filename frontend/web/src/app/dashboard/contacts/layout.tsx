import type { ReactNode } from "react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";

export default function ContactsLayout({ children }: { children: ReactNode }) {
  return <CrmAntdProvider>{children}</CrmAntdProvider>;
}
