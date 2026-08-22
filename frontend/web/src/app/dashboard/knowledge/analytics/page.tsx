import { Suspense } from "react";
import { AnalyticsPage } from "@/features/dashboard/knowledge/analytics-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <AnalyticsPage />
    </Suspense>
  );
}
