import type { ReactNode } from "react";
import { CrmAntdProvider } from "@/components/providers/antd-provider";
import { KnowledgeShell } from "@/features/dashboard/knowledge/knowledge-shell";

export default function KnowledgeLayout({ children }: { children: ReactNode }) {
  return (
    <CrmAntdProvider>
      <KnowledgeShell>{children}</KnowledgeShell>
    </CrmAntdProvider>
  );
}
