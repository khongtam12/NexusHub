import { Suspense } from "react";
import { ReportsPage } from "@/features/dashboard/reports/reports-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <ReportsPage />
    </Suspense>
  );
}
