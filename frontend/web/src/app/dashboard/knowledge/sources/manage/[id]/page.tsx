import { Suspense } from "react";
import { SourceDetailPage } from "@/features/dashboard/knowledge/source-detail-page";

export default function Page() {
  return (
    <Suspense fallback={null}>
      <SourceDetailPage />
    </Suspense>
  );
}
