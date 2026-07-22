import type { ReactNode } from "react";
import { SettingsSidebar } from "./components/settings-sidebar";

export function SettingsLayout({ children }: { children: ReactNode }) {
  return (
    <div className="flex h-full w-full overflow-hidden bg-[#090a0d]">
      {/* Left panel: settings side navigation */}
      <SettingsSidebar />
      
      {/* Right panel: settings content slot */}
      <div className="flex-1 h-full flex flex-col overflow-hidden bg-[#090a0d]">
        {children}
      </div>
    </div>
  );
}
export default SettingsLayout;
