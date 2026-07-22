import type { ReactNode } from "react";

export function DashboardFrame({ children }: { children: ReactNode }) {
  return (
    <div className="flex-1 h-full min-h-0 overflow-hidden rounded-[24px] border border-white/8 bg-[#181b23] shadow-[0_30px_80px_rgba(0,0,0,0.35)]">
      <div className="flex flex-col h-full w-full overflow-hidden">{children}</div>
    </div>
  );
}
