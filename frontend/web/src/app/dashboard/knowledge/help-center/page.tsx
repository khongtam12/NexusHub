import { Suspense } from "react";
import { HelpCenterSettingsPage } from "@/features/dashboard/knowledge/help-center-settings-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <HelpCenterSettingsPage />
    </Suspense>
  );
}
