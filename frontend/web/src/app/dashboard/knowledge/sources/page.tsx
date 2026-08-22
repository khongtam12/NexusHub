import { Suspense } from "react";
import { SourcesPage } from "@/features/dashboard/knowledge/sources-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <SourcesPage />
    </Suspense>
  );
}
