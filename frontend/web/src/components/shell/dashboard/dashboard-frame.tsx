import type { ReactNode } from "react";

export function DashboardFrame({ children }: { children: ReactNode }) {
  return (
    <div className="min-h-0 flex-1 overflow-hidden rounded-[28px] border border-white/8 bg-[#181b23] shadow-[0_30px_80px_rgba(0,0,0,0.35)]">
      <div className="h-full overflow-auto">{children}</div>
    </div>
  );
}
