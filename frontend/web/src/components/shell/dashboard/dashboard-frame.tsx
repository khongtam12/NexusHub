import type { ReactNode } from "react";

export function DashboardFrame({ children }: { children: ReactNode }) {
  return (
    <div className="flex-1 h-full min-h-0 overflow-hidden rounded-3xl border border-white/8 bg-[#090a0d] shadow-[0_20px_60px_rgba(0,0,0,0.4)]">
      <div className="flex flex-col h-full w-full overflow-hidden bg-[#090a0d]">{children}</div>
    </div>
  );
}
