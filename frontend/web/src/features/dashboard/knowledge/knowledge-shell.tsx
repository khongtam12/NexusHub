"use client";

import { Suspense, type ReactNode } from "react";
import { usePathname } from "next/navigation";
import { KnowledgeNavSidebar } from "@/components/crm/knowledge-nav-sidebar";

// Editor route (`/dashboard/knowledge/contents/[id]`) tự quản lý bề rộng
// riêng — F4 sẽ nhồi thêm panel phải, sidebar 240px nữa là hỏng bố cục
// (knowledge-f1-navigation-plan-v0.1.md §3 quyết định D2/D3).
function isFullWidthRoute(pathname: string): boolean {
  return /^\/dashboard\/knowledge\/contents\/[^/]+/.test(pathname);
}

export function KnowledgeShell({ children }: { children: ReactNode }) {
  const pathname = usePathname();

  if (isFullWidthRoute(pathname)) {
    return <div className="flex h-full w-full">{children}</div>;
  }

  return (
    <div className="flex h-full w-full overflow-hidden">
      <Suspense fallback={<div className="w-60 shrink-0 border-r border-white/5 bg-[#0c0d11]" />}>
        <KnowledgeNavSidebar />
      </Suspense>
      <div className="flex-1 h-full overflow-y-auto">{children}</div>
    </div>
  );
}
