import type { ReactNode } from "react";
import { Suspense } from "react";
import { SettingsSidebar } from "./components/settings-sidebar";

export function SettingsLayout({ children }: { children: ReactNode }) {
  return (
      <div className="flex h-full w-full overflow-hidden bg-[#090a0d]">
        {/* Left panel: settings side navigation */}
        <Suspense
          fallback={
            <div className="flex h-full w-[260px] shrink-0 border-r border-[#1e202c]/80 bg-[#0d0e12]" />
          }
        >
          <SettingsSidebar />
        </Suspense>

        {/* Right panel: settings content slot */}
        <div className="flex h-full flex-1 flex-col overflow-y-auto bg-[#090a0d]">
          {children}
        </div>
      </div>
  );
}
export default SettingsLayout;
